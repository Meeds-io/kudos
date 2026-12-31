/*
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.kudos.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

import org.exoplatform.commons.utils.ListAccess;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

/**
 * Finds the space a kudos is for, or is published in, from what the assistant
 * gives: the space's id, its pretty name, its group id, or the name it is
 * displayed with. The tools that find a space give its id and its displayed
 * name, never its pretty name (EXO-98674).
 * <p>
 * A displayed name is looked up among the spaces the sender is a member of,
 * ignoring case and repeated whitespace. A number is read as an id first, as the
 * tools give ids: a space that is only displayed with that number is then not
 * looked up. Several spaces of one name are refused with their ids, and a space
 * the sender may not even list is refused in the same words as one that doesn't
 * exist.
 */
class KudosSpaceResolver {

  /** The refusal of a space that isn't found, or that the sender may not list. */
  static final String        MSG_NOT_FOUND  =
                                           "No space found matching '%s'. Find it with search_spaces or get_my_spaces and pass its space_id;"
                                               + " if several spaces could be the one meant, ask the user which one.";

  /** The refusal of a name that several spaces carry. */
  static final String        MSG_SEVERAL    =
                                         "Several spaces match '%s': %s. Tell them apart with get_space_by_id, ask the user which one they"
                                             + " mean, then call again with its space_id.";

  /** The refusal of a number that is a space's id and another one's pretty name. */
  static final String        MSG_NUMBER     =
                                        "'%s' is the space_id of '%s' and also the short name of another space, '%s'. Ask the user which one"
                                            + " they mean. For the first one, call again with '%s'. This tool can't send a kudos to the"
                                            + " other one.";

  /** The refusal of a space whose pretty name reads as another space's id. */
  static final String        MSG_DIGITS     =
                                        "A kudos can't be sent to the space '%s' with this tool: its short name is a number, which is read as"
                                            + " an id. Tell the user, and don't call again for that space.";

  /** The fixed text of a failure to read the spaces. */
  static final String        MSG_NOT_READ   = "The space of the kudos could not be read";

  /** The most spaces a refusal names. */
  private static final int   MAX_NAMED      = 5;

  private static final String SPACE_GROUP   = "/spaces/";

  private final SpaceService spaceService;

  /**
   * @param spaceService reads the spaces
   */
  KudosSpaceResolver(SpaceService spaceService) {
    this.spaceService = spaceService;
  }

  /**
   * Finds the one space that a value names, for a sender.
   *
   * @param value the space's id, pretty name, group id or displayed name
   * @param username who sends the kudos
   * @return the space, never null
   * @throws KudosSpaceRefusedException when no space the sender may list is
   *           named so, when several are, or when a kudos can't tell the space
   *           from another one
   * @throws IllegalStateException with a fixed text when the spaces can't be
   *           read: the text of the failure never reaches the assistant
   */
  Space resolve(String value, String username) {
    try {
      return find(value, username);
    } catch (KudosSpaceRefusedException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException(MSG_NOT_READ, e);
    }
  }

  /**
   * Finds the space as {@link #resolve(String, String)} does, its failures as
   * they are.
   *
   * @param value the space's id, pretty name, group id or displayed name
   * @param username who sends the kudos
   * @return the space, never null
   * @throws Exception a {@link KudosSpaceRefusedException} when the space is
   *           refused, any other when the spaces can't be read
   */
  private Space find(String value, String username) throws Exception {
    String wanted = StringUtils.trimToEmpty(value);
    List<Space> found = new ArrayList<>();
    if (!wanted.isEmpty()) {
      Space named = findByName(wanted);
      Space identified = StringUtils.isNumeric(wanted) ? spaceService.getSpaceById(wanted) : null;
      boolean isNamed = named != null && spaceService.canListSpace(named, username);
      boolean isIdentified = identified != null && spaceService.canListSpace(identified, username);
      if (isNamed && isIdentified && !isSame(named, identified) && wanted.equals(named.getPrettyName())) {
        throw new KudosSpaceRefusedException(MSG_NUMBER.formatted(value,
                                                                  identified.getDisplayName(),
                                                                  named.getDisplayName(),
                                                                  identified.getPrettyName()));
      } else if (isIdentified) {
        found.add(identified);
      } else {
        if (isNamed) {
          found.add(named);
        }
        // a pretty name may be the displayed name of another space
        findByDisplayName(wanted, username).stream()
                                           .filter(space -> found.stream().noneMatch(other -> isSame(space, other)))
                                           .forEach(found::add);
      }
    }
    if (found.isEmpty()) {
      throw new KudosSpaceRefusedException(MSG_NOT_FOUND.formatted(value));
    } else if (found.size() > 1) {
      throw new KudosSpaceRefusedException(MSG_SEVERAL.formatted(value, describe(found)));
    }
    Space space = found.get(0);
    checkNotReadAsAnother(space);
    return space;
  }

  /**
   * @param space a space
   * @param other a space
   * @return true when both are the same space
   */
  static boolean isSame(Space space, Space other) {
    return StringUtils.equals(space.getId(), other.getId());
  }

  /**
   * @param name a pretty name or a group id
   * @return the space, null when there is none
   */
  private Space findByName(String name) {
    Space space = spaceService.getSpaceByPrettyName(name);
    if (space == null) {
      space = spaceService.getSpaceByGroupId(name);
    }
    if (space == null) {
      space = spaceService.getSpaceByGroupId(SPACE_GROUP + name);
    }
    return space;
  }

  /**
   * Reads every space of the sender from the database: the spaces search may
   * not know yet a second space of that name. They are read at once, as two
   * spaces of one name have no fixed order between two pages.
   *
   * @param name a displayed name
   * @param username who sends the kudos
   * @return the sender's spaces displayed with that name
   * @throws Exception when the spaces can't be read
   */
  private List<Space> findByDisplayName(String name, String username) throws Exception {
    String wanted = normalize(name);
    List<Space> found = new ArrayList<>();
    ListAccess<Space> spaces = spaceService.getMemberSpaces(username);
    int size = spaces == null ? 0 : spaces.getSize();
    if (size > 0) {
      for (Space space : spaces.load(0, size)) {
        if (space != null && wanted.equals(normalize(space.getDisplayName()))) {
          found.add(space);
        }
      }
    }
    return found;
  }

  /**
   * Refuses a space whose pretty name is the id of another space:
   * {@code KudosService} reads that name as an id first, and would check the
   * sender's right to post on the other space.
   *
   * @param space the space found
   */
  private void checkNotReadAsAnother(Space space) {
    if (StringUtils.isNumeric(space.getPrettyName())) {
      Space other = spaceService.getSpaceById(space.getPrettyName());
      if (other != null && !isSame(space, other)) {
        throw new KudosSpaceRefusedException(MSG_DIGITS.formatted(space.getDisplayName()));
      }
    }
  }

  /**
   * @param spaces the spaces a value names
   * @return the names and ids of the {@value #MAX_NAMED} first ones, and how
   *         many more there are
   */
  private String describe(List<Space> spaces) {
    String named = spaces.stream()
                         .limit(MAX_NAMED)
                         .map(space -> "'%s' (space_id %s)".formatted(space.getDisplayName(), space.getId()))
                         .collect(Collectors.joining(", "));
    return spaces.size() > MAX_NAMED ? "%s and %s more".formatted(named, spaces.size() - MAX_NAMED) : named;
  }

  /**
   * @param name a displayed name
   * @return the name in lower case, its whitespace trimmed and not repeated
   */
  private String normalize(String name) {
    return StringUtils.normalizeSpace(StringUtils.trimToEmpty(name)).toLowerCase(Locale.ROOT);
  }

}

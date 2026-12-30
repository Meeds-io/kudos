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

import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

import io.meeds.mcp.server.plugin.McpToolCallPrecheck;

/**
 * Refuses a kudos for a space, or published in one, before the user is asked to
 * approve it, when {@code send_kudos} would refuse the space once run: a space
 * that isn't found, a name several spaces have, a space where the sender may
 * not post (EXO-98674). The assistant then tells the user, or asks which space,
 * instead of showing a card that nothing could honour. It reads and changes
 * nothing; the tool finds the space again, and {@code KudosService} checks the
 * rights again, once approved. A kudos that names no space isn't checked here.
 */
@Service(KudosSpacePrecheck.BEAN_NAME)
@Profile("mcp-server")
public class KudosSpacePrecheck implements McpToolCallPrecheck {

  /** The bean's name, unique across the add-ons' prechecks. */
  public static final String       BEAN_NAME       = "kudosSpacePrecheck";

  /** The tool whose calls this precheck checks. */
  public static final String       TOOL            = "send_kudos";

  /** The refusal of a space where the sender may not post. */
  static final String              MSG_CANNOT_POST =
                                                   "You are not allowed to post kudos in the space '%s'. You must be a space member who is"
                                                       + " allowed to post (a redactor). Tell the user, and don't call again for that space.";

  /** The fixed text of a failure that is no refusal of the space. */
  static final String              MSG_NOT_CHECKED = "The space of the kudos could not be checked";

  private final SpaceService       spaceService;

  private final KudosSpaceResolver resolver;

  /**
   * @param spaceService reads the spaces and the sender's rights on them
   */
  @Autowired
  public KudosSpacePrecheck(SpaceService spaceService) {
    this.spaceService = spaceService;
    this.resolver = new KudosSpaceResolver(spaceService);
  }

  /**
   * @param toolName the MCP tool name
   * @return true for {@value #TOOL} only
   */
  @Override
  public boolean supports(String toolName) {
    return TOOL.equals(toolName);
  }

  /**
   * Finds the space as {@link KudosMcpTool#sendKudos} does, for the user the
   * call runs as, and checks that they may post in it.
   *
   * @param toolName the MCP tool name
   * @param arguments the call arguments, camel-case keys
   * @param username the user the call runs as
   * @throws IllegalArgumentException with a text written for the assistant when
   *           the space is refused
   * @throws IllegalStateException with a fixed text when the space can't be
   *           checked
   */
  @Override
  public void check(String toolName, Map<String, Object> arguments, String username) {
    String published = text(arguments, "spacePrettyName");
    String receiving = KudosMcpTool.SPACE_RECEIVER_TYPE.equalsIgnoreCase(text(arguments, "receiverType")) ? text(arguments,
                                                                                                                 "receiverId")
                                                                                                          : null;
    try {
      Space space = receiving == null ? null : resolver.resolve(receiving, username);
      if (published != null) {
        Space publishedIn = resolver.resolve(published, username);
        if (space != null && !KudosSpaceResolver.isSame(space, publishedIn)) {
          throw new KudosSpaceRefusedException(KudosMcpTool.MSG_OTHER_SPACE);
        }
        space = publishedIn;
      }
      if (space != null && !spaceService.canRedactOnSpace(space, username)) {
        throw new KudosSpaceRefusedException(MSG_CANNOT_POST.formatted(space.getDisplayName()));
      }
    } catch (KudosSpaceRefusedException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new IllegalStateException(MSG_NOT_CHECKED, e);
    }
  }

  /**
   * @param arguments the call arguments
   * @param name an argument's name
   * @return its text, trimmed, null when it is omitted or blank
   */
  private String text(Map<String, Object> arguments, String name) {
    Object value = arguments.get(name);
    return value == null ? null : StringUtils.trimToNull(String.valueOf(value));
  }

}

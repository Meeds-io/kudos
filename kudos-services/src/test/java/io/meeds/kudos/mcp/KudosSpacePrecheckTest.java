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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.utils.ListAccess;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

/**
 * Pins which spaces a kudos is refused for before its approval card, and what
 * the assistant reads then.
 */
class KudosSpacePrecheckTest {

  private static final String USERNAME = "testuser1";

  private final List<Space>   mySpaces = new ArrayList<>();

  private SpaceService        spaceService;

  private KudosSpacePrecheck  precheck;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() throws Exception {
    spaceService = mock(SpaceService.class);
    ListAccess<Space> memberSpaces = mock(ListAccess.class);
    when(memberSpaces.getSize()).thenAnswer(call -> mySpaces.size());
    when(memberSpaces.load(anyInt(), anyInt())).thenAnswer(call -> {
      int offset = call.getArgument(0);
      int limit = call.getArgument(1);
      return mySpaces.subList(offset, offset + limit).toArray(new Space[0]);
    });
    when(spaceService.getMemberSpaces(USERNAME)).thenReturn(memberSpaces);
    precheck = new KudosSpacePrecheck(spaceService);
  }

  /** Mutant: another tool checked, or none. */
  @Test
  void checksOnlySendKudos() {
    assertTrue(precheck.supports("send_kudos"));
    assertFalse(precheck.supports("send_kudos_on_activity"));
    assertFalse(precheck.supports("list_received_kudos"));
  }

  /** The server reads it through a proxy of its class, by its name. */
  @Test
  void isANamedServiceThatCanBeProxied() {
    assertEquals("kudosSpacePrecheck", KudosSpacePrecheck.class.getAnnotation(Service.class).value());
    assertFalse(Modifier.isFinal(KudosSpacePrecheck.class.getModifiers()));
  }

  /** Mutant: a kudos without a space checked, and so refused. */
  @Test
  void leavesAKudosWithoutASpaceAlone() {
    assertDoesNotThrow(() -> check("user", "receiver1", null));
    assertDoesNotThrow(() -> check("user", "receiver1", "  "));
    assertDoesNotThrow(() -> check(null, null, null));
    verifyNoInteractions(spaceService);
  }

  /** Mutants: the id, the pretty name or the displayed name not looked up. */
  @Test
  void acceptsTheIdThePrettyNameAndTheDisplayedName() {
    mine("500", "team_engineering", "Team Engineering");

    for (String value : List.of("500", " 500 ", "team_engineering", "Team Engineering", " team   engineering ")) {
      assertDoesNotThrow(() -> check("user", "receiver1", value), value);
      assertDoesNotThrow(() -> check("space", value, null), value);
      assertDoesNotThrow(() -> check("Space", value, "500"), value);
    }
  }

  /** Mutant: the group id not looked up, with its prefix or without. */
  @Test
  void acceptsTheGroupId() {
    Space space = mine("500", "team_engineering", "Engineering");
    when(spaceService.getSpaceByGroupId("/spaces/old_name")).thenReturn(space);

    assertDoesNotThrow(() -> check("user", "receiver1", "/spaces/old_name"));
    assertDoesNotThrow(() -> check("space", "old_name", null));
  }

  /** Mutant: only the first ones of the user's spaces read. */
  @Test
  void findsANameAmongManySpaces() {
    for (int i = 0; i < 230; i++) {
      mine(String.valueOf(1000 + i), "s" + i, "Space " + i);
    }

    assertDoesNotThrow(() -> check("user", "receiver1", "Space 229"));
  }

  /** Mutant: the unknown space let through to the card. */
  @Test
  void refusesASpaceThatIsNotFound() {
    mine("500", "team_engineering", "Team Engineering");

    String message = refusal("user", "receiver1", "Engineering");

    assertEquals("No space found matching 'Engineering'. Find it with search_spaces or get_my_spaces and pass its space_id;"
        + " if several spaces could be the one meant, ask the user which one.", message);
    assertEquals(message, refusal("space", "Engineering", null));
  }

  /**
   * A space the user may not list is refused in the words of an unknown one.
   * Mutant: its existence told, by another text or by its name.
   */
  @Test
  void neverTellsThatAHiddenSpaceExists() {
    Space hidden = space("600", "board_only", "Board only");
    when(spaceService.canListSpace(hidden, USERNAME)).thenReturn(false);

    for (String value : List.of("600", "board_only")) {
      assertEquals(KudosSpaceResolver.MSG_NOT_FOUND.formatted(value), refusal("user", "receiver1", value));
      assertEquals(KudosSpaceResolver.MSG_NOT_FOUND.formatted(value), refusal("space", value, null));
    }
    verify(spaceService, never()).canRedactOnSpace(any(), (String) any());
  }

  /** Mutants: the first of them taken; their ids left out. */
  @Test
  void refusesANameThatSeveralSpacesHave() {
    mine("500", "sales", "Sales");
    mine("501", "sales_1", "SALES");

    for (String value : List.of("Sales", "sales")) {
      String message = refusal("user", "receiver1", value);
      assertTrue(message.startsWith("Several spaces match '" + value + "': "), message);
      assertTrue(message.contains("'Sales' (space_id 500)"), message);
      assertTrue(message.contains("'SALES' (space_id 501)"), message);
      assertTrue(message.endsWith("Tell them apart with get_space_by_id, ask the user which one they mean, then call"
          + " again with its space_id."), message);
    }
    assertDoesNotThrow(() -> check("user", "receiver1", "501"));
  }

  /** Mutant: the list cut without a word. */
  @Test
  void tellsHowManyMoreSpacesHaveTheName() {
    for (int i = 0; i < 7; i++) {
      mine(String.valueOf(500 + i), "sales_" + i, "Sales");
    }

    String message = refusal("user", "receiver1", "Sales");

    assertTrue(message.contains("'Sales' (space_id 504) and 2 more. "), message);
    assertFalse(message.contains("505"), message);
  }

  /**
   * The id of a space is the short name of another one, displayed with that
   * number too. Mutants: either one taken; the user sent back to a value that
   * is refused again.
   */
  @Test
  void asksWhichSpaceANumberMeans() {
    mine("500", "legal_1", "Legal");
    mine("700", "500", "500");

    assertEquals("'500' is the space_id of 'Legal' and also the short name of another space, '500'. Ask the user which one they mean."
        + " For the first one, call again with 'legal_1'. This tool can't send a kudos to the other one.",
                 refusal("user", "receiver1", "500"));
    assertDoesNotThrow(() -> check("user", "receiver1", "legal_1"));
  }

  /** Mutant: an id refused for a space that only an old group id names so. */
  @Test
  void takesTheIdRatherThanAGroupIdOfThatNumber() {
    mine("500", "legal", "Legal");
    Space renamed = mine("700", "projects", "Projects");
    when(spaceService.getSpaceByGroupId("/spaces/500")).thenReturn(renamed);

    assertDoesNotThrow(() -> check("space", "500", "legal"));
  }

  /** Mutant: a right id refused, or the hidden space told. */
  @Test
  void takesTheIdWhenTheSpaceOfThatNameIsHidden() {
    mine("500", "legal", "Legal");
    space("700", "500", "Board only");

    assertDoesNotThrow(() -> check("user", "receiver1", "500"));
  }

  /** Mutant: the right to post not checked, for either kind of kudos. */
  @Test
  void refusesASpaceWhereTheUserMayNotPost() {
    Space space = mine("500", "news", "Company news");
    when(spaceService.canRedactOnSpace(space, USERNAME)).thenReturn(false);

    String message = refusal("user", "receiver1", "500");

    assertTrue(message.startsWith("You are not allowed to post kudos in the space 'Company news'."), message);
    assertEquals(message, refusal("space", "500", null));
  }

  /** Mutant: the two spaces not compared. */
  @Test
  void refusesAKudosForASpacePublishedInAnotherOne() {
    mine("500", "sales", "Sales");
    mine("501", "news", "Company news");

    assertEquals(KudosMcpTool.MSG_OTHER_SPACE, refusal("space", "500", "501"));
  }

  /**
   * KudosService reads a pretty name as an id first: it would check the right
   * to post on space 7. Mutant: the space let through.
   */
  @Test
  void refusesASpaceWhosePrettyNameIsTheIdOfAnother() {
    mine("500", "7", "7");
    space("7", "legal", "Legal");

    String message = refusal("user", "receiver1", "500");

    assertEquals(KudosSpaceResolver.MSG_DIGITS.formatted("7"), message);
    assertFalse(message.contains("Legal"), message);
  }

  /** Mutant: a pretty name made of digits refused when no space has that id. */
  @Test
  void acceptsAPrettyNameOfDigitsThatIsNoOtherSpace() {
    mine("500", "2026", "2026");

    assertDoesNotThrow(() -> check("user", "receiver1", "2026"));
  }

  /**
   * What a storage says never reaches the assistant. Mutant: its exception let
   * out as a refusal.
   */
  @Test
  void hidesTheTextOfAFailure() {
    IllegalArgumentException failure = new IllegalArgumentException("SELECT * FROM SOC_SPACES");
    when(spaceService.getSpaceByPrettyName("500")).thenThrow(failure);

    IllegalStateException e = assertThrows(IllegalStateException.class, () -> check("user", "receiver1", "500"));

    assertEquals("The space of the kudos could not be checked", e.getMessage());
    assertSame(failure, e.getCause().getCause());
  }

  /** Mutant: a failure to list the user's spaces read as « no such space ». */
  @Test
  void aFailureToListTheSpacesIsNoRefusal() {
    when(spaceService.getMemberSpaces(USERNAME)).thenThrow(new IllegalStateException("connection closed"));

    IllegalStateException e = assertThrows(IllegalStateException.class, () -> check("user", "receiver1", "Sales"));

    assertEquals("The space of the kudos could not be checked", e.getMessage());
  }

  /** Checks a call as the server does before its card. */
  private void check(String receiverType, String receiverId, String spacePrettyName) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("receiverType", receiverType);
    arguments.put("receiverId", receiverId);
    arguments.put("message", "Great work!");
    arguments.put("spacePrettyName", spacePrettyName);
    precheck.check("send_kudos", arguments, USERNAME);
  }

  private String refusal(String receiverType, String receiverId, String spacePrettyName) {
    return assertThrows(KudosSpaceRefusedException.class,
                        () -> check(receiverType, receiverId, spacePrettyName)).getMessage();
  }

  /** A space the user is a member of, and may post in. */
  private Space mine(String id, String prettyName, String displayName) {
    Space space = space(id, prettyName, displayName);
    mySpaces.add(space);
    when(spaceService.canListSpace(space, USERNAME)).thenReturn(true);
    when(spaceService.canRedactOnSpace(eq(space), eq(USERNAME))).thenReturn(true);
    return space;
  }

  private Space space(String id, String prettyName, String displayName) {
    Space space = new Space();
    space.setId(id);
    space.setPrettyName(prettyName);
    space.setDisplayName(displayName);
    when(spaceService.getSpaceById(id)).thenReturn(space);
    when(spaceService.getSpaceByPrettyName(prettyName)).thenReturn(space);
    return space;
  }

}

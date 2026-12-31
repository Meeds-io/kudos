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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URL;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.meeds.mcp.server.model.SimpleToolDefinition;
import io.meeds.mcp.server.model.ToolDefinitionUpgrade;
import io.meeds.mcp.server.util.McpToolUtils;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins how {@code send_kudos} tells the assistant to name a space, and the
 * {@code ai-tool-definition-upgrades.json} that lets a server that saved an
 * earlier text take this one.
 */
class KudosToolDefinitionUpgradesTest {

  /**
   * The commits that shipped each earlier definition of the tool, kept as test
   * resources: 91b9caae (first one), 69833e60 (a kudos in a space) and 30b98c33
   * (who sends).
   */
  private static final List<String> SHIPPED_COMMITS = List.of("91b9caae", "69833e60", "30b98c33");

  /**
   * The spaces tools give a space's id and displayed name, never its pretty
   * name. Mutants: the pretty name asked for again, in the description or in
   * one of the two arguments; the question to the user dropped.
   *
   * @throws Exception when the shipped definition can't be read
   */
  @Test
  void asksForTheIdThatTheSpacesToolsGive() throws Exception {
    SimpleToolDefinition tool = sendKudos(KudosMcpTool.class, "ai-tool-definitions.json");
    JsonNode properties = JsonMapper.builder().build().readTree(tool.getInputSchema()).path("properties");
    String receiver = properties.path("receiver_id").path("description").asString();
    String space = properties.path("space_pretty_name").path("description").asString();

    assertTrue(tool.getDescription().contains("for a space use search_spaces, or get_my_spaces, to get its space_id"));
    assertTrue(tool.getDescription().contains("If several spaces could be the one the user means, ask them which one before calling this."));
    assertTrue(tool.getDescription().contains("pass that space's space_id in space_pretty_name"));
    assertFalse(tool.getDescription().contains("pretty name"));
    assertTrue(receiver.contains("this is the space's space_id (resolve with search_spaces or get_my_spaces)"), receiver);
    assertTrue(space.startsWith("The space_id of the space the kudos must be published in"), space);
  }

  /**
   * Mutants: a digest dropped, mistyped or added; the current one listed, which
   * would make the next change of the text look like an administrator's edit.
   *
   * @throws Exception when a definition can't be read
   */
  @Test
  void listsEveryEarlierTextAndNeverTheCurrentOne() throws Exception {
    List<ToolDefinitionUpgrade> upgrades =
                                         McpToolUtils.parseToolDefinitionUpgrades(resource(KudosMcpTool.class,
                                                                                           "ai-tool-definition-upgrades.json"));
    Set<String> earlier = new HashSet<>();
    for (String commit : SHIPPED_COMMITS) {
      earlier.add(digest(sendKudos(KudosToolDefinitionUpgradesTest.class, "kudos-tool-definitions-history/" + commit + ".json")));
    }

    assertEquals(1, upgrades.size());
    assertEquals("send_kudos", upgrades.get(0).name());
    assertEquals(3, earlier.size());
    assertEquals(earlier, Set.copyOf(upgrades.get(0).replacedDefinitions()));
    assertFalse(earlier.contains(digest(sendKudos(KudosMcpTool.class, "ai-tool-definitions.json"))));
  }

  private static String digest(SimpleToolDefinition tool) {
    return McpToolUtils.definitionDigest(tool.getDescription(), tool.getInputSchema());
  }

  private static SimpleToolDefinition sendKudos(Class<?> module, String name) throws Exception {
    return McpToolUtils.parseToolDefinitions(resource(module, name))
                       .stream()
                       .filter(tool -> "send_kudos".equals(tool.getName()))
                       .findFirst()
                       .orElseThrow();
  }

  /** The file in the module's own folder: another add-on ships one of the same name. */
  private static URL resource(Class<?> module, String name) throws Exception {
    URL classes = module.getProtectionDomain().getCodeSource().getLocation();
    return new File(new File(classes.toURI()), name).toURI().toURL();
  }

}

/*
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.kudos.portlet;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Reads every JSP of the webapp: each value printed in a script is either
 * written by an encoder or a typed value.
 */
class KudosJspScriptValuesTest {

  private static final Path        JSP_FOLDER    = Path.of("src/main/webapp/WEB-INF/pages");

  // printed as they are where the page declares them as a boolean or a number
  private static final Set<String> TYPED_VALUES  = Set.of("canEdit");

  // printed as they are: the ids the platform writes
  private static final Set<String> SERVER_VALUES = Set.of("portletStorageId");

  private static final Pattern     SCRIPT        = Pattern.compile("<script[^>]*>(.*?)</script>", Pattern.DOTALL);

  private static final Pattern     EXPRESSION    = Pattern.compile("<%=(.*?)%>", Pattern.DOTALL);

  private static final Pattern     ENCODED_VALUE = Pattern.compile("Utils\\.toScriptString\\(\\w+\\)");

  private static final Pattern     QUOTED_PRINT  = Pattern.compile("['\"`]<%=(.*?)%>|<%=((?:(?!%>).)*?)%>['\"`]",
                                                                   Pattern.DOTALL);

  @ParameterizedTest
  @MethodSource("jsps")
  void everyScriptValueIsEncodedOrTyped(Path jsp) throws IOException {
    String content = read(jsp);
    for (String value : scriptValues(content)) {
      assertTrue(isTyped(content, value) || SERVER_VALUES.contains(value) || ENCODED_VALUE.matcher(value).matches(),
                 jsp + " prints a script value that is neither encoded nor typed: " + value);
      // a simple name is the shared class only where the JSP imports it
      assertTrue(!value.startsWith("Utils.") || content.contains("import=\"org.exoplatform.social.webui.Utils\""),
                 jsp + " does not import the class of: " + value);
    }
  }

  @ParameterizedTest
  @MethodSource("jsps")
  void noQuotesSurroundAnEncoder(Path jsp) throws IOException {
    Matcher script = SCRIPT.matcher(read(jsp));
    while (script.find()) {
      Matcher quoted = QUOTED_PRINT.matcher(script.group(1));
      while (quoted.find()) {
        String value = (quoted.group(1) == null ? quoted.group(2) : quoted.group(1)).strip();
        assertTrue(!ENCODED_VALUE.matcher(value).matches(), jsp + " puts quotes around: " + value);
      }
    }
  }

  // a name is typed only where the page itself declares it so
  private static boolean isTyped(String content, String value) {
    return TYPED_VALUES.contains(value)
           && Pattern.compile("\\b(boolean|int|long)\\s+" + value + "\\s*[=;]").matcher(content).find();
  }

  private static Stream<Path> jsps() throws IOException {
    try (Stream<Path> files = Files.walk(JSP_FOLDER)) {
      return files.filter(file -> file.toString().endsWith(".jsp")).sorted().toList().stream();
    }
  }

  private static List<String> scriptValues(String content) {
    return SCRIPT.matcher(content)
                 .results()
                 .flatMap(script -> EXPRESSION.matcher(script.group(1)).results())
                 .map(expression -> expression.group(1).strip())
                 .toList();
  }

  private static String read(Path jsp) throws IOException {
    return Files.readString(jsp, StandardCharsets.UTF_8);
  }

}

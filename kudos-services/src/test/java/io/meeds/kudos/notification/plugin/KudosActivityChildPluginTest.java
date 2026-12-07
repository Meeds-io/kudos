/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2025 Meeds Association contact@meeds.io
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
package io.meeds.kudos.notification.plugin;

import static io.meeds.kudos.service.utils.Utils.KUDOS_ACTIVITY_COMMENT_TYPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.model.NotificationInfo;
import org.exoplatform.commons.api.notification.plugin.NotificationPluginUtils;
import org.exoplatform.commons.api.notification.service.template.TemplateContext;
import org.exoplatform.commons.notification.template.TemplateUtils;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.social.notification.plugin.SocialNotificationUtils;

import io.meeds.kudos.BaseKudosTest;
import io.meeds.kudos.model.Kudos;
import io.meeds.kudos.service.KudosService;

@SpringJUnitConfig(BaseKudosTest.class)
public class KudosActivityChildPluginTest extends BaseKudosTest {

  private static final long   KUDOS_BY_ACTIVITY_ID = 5l;

  private static final String KUDOS_MESSAGE        = "KUDOS_MESSAGE";

  /**
   * The key the content transformer of social reads the recipient from. It is
   * spelled out here on purpose: the test pins the contract between the two
   * modules, not this module's own constant.
   */
  private static final String RECIPIENT_KEY        = "RECIPIENT";

  private static final String RECIPIENT            = "recipient";

  private static final String SENDER               = "sender-user";

  private static final String LANGUAGE             = "fr";

  private static final String RENDERED_CONTENT     = "rendered-content";

  @MockitoBean
  private KudosService        kudosService;

  @MockitoBean
  private NotificationContext ctx;

  @MockitoBean
  private InitParams          initParams;

  @MockitoBean
  private NotificationInfo    notification;

  @MockitoBean
  private Kudos               kudos;

  @Test
  public void testGetId() {
    KudosActivityChildPlugin kudosActivityChildPlugin = new KudosActivityChildPlugin(initParams);
    kudosActivityChildPlugin.kudosService = kudosService;
    assertEquals(KUDOS_ACTIVITY_COMMENT_TYPE, kudosActivityChildPlugin.getId());
  }

  @Test
  public void testIsValid() {
    KudosActivityChildPlugin kudosActivityChildPlugin = new KudosActivityChildPlugin(initParams);
    kudosActivityChildPlugin.kudosService = kudosService;
    assertFalse(kudosActivityChildPlugin.isValid(null));
  }

  @Test
  public void testMakeContent() {
    KudosActivityChildPlugin kudosActivityChildPlugin = new KudosActivityChildPlugin(initParams);
    kudosActivityChildPlugin.kudosService = kudosService;
    when(kudosService.getKudosByActivityId(KUDOS_BY_ACTIVITY_ID)).thenReturn(kudos);
    when(kudos.getMessage()).thenReturn(KUDOS_MESSAGE);
    when(ctx.getNotificationInfo()).thenReturn(notification);
    when(notification.getValueOwnerParameter(SocialNotificationUtils.ACTIVITY_ID.getKey())).thenReturn(String.valueOf(KUDOS_BY_ACTIVITY_ID));

    assertTrue(Strings.CS.contains(kudosActivityChildPlugin.makeContent(ctx), KUDOS_MESSAGE));
  }

  /**
   * The child plugin renders the kudos message in a context of its own, which
   * the parent's context does not reach: it names the receiver of the
   * notification (never its sender), and still carries the plugin, the
   * receiver's language and the message.
   */
  @Test
  public void testTemplateContextNamesTheRecipient() {
    KudosActivityChildPlugin kudosActivityChildPlugin = new KudosActivityChildPlugin(initParams);
    kudosActivityChildPlugin.kudosService = kudosService;
    when(kudosService.getKudosByActivityId(KUDOS_BY_ACTIVITY_ID)).thenReturn(kudos);
    when(kudos.getMessage()).thenReturn(KUDOS_MESSAGE);
    NotificationInfo recipientNotification = NotificationInfo.instance().key(KUDOS_ACTIVITY_COMMENT_TYPE).setId("1");
    recipientNotification.setFrom(SENDER);
    recipientNotification.setTo(RECIPIENT);
    recipientNotification.with(SocialNotificationUtils.ACTIVITY_ID.getKey(), String.valueOf(KUDOS_BY_ACTIVITY_ID));
    when(ctx.getNotificationInfo()).thenReturn(recipientNotification);
    AtomicReference<TemplateContext> renderedContext = new AtomicReference<>();

    String content;
    try (MockedStatic<NotificationPluginUtils> notificationPluginUtils = mockStatic(NotificationPluginUtils.class);
         MockedStatic<TemplateUtils> templateUtils = mockStatic(TemplateUtils.class)) {
      notificationPluginUtils.when(() -> NotificationPluginUtils.getLanguage(RECIPIENT)).thenReturn(LANGUAGE);
      templateUtils.when(() -> TemplateUtils.processGroovy(any(TemplateContext.class))).thenAnswer(invocation -> {
        renderedContext.set(invocation.getArgument(0));
        return RENDERED_CONTENT;
      });
      content = kudosActivityChildPlugin.makeContent(ctx);
    }

    assertEquals(RENDERED_CONTENT, content);
    TemplateContext templateContext = renderedContext.get();
    assertNotNull(templateContext, "The kudos message was not rendered");
    assertEquals(RECIPIENT, templateContext.get(RECIPIENT_KEY), "The template context must name the receiver of the notification");
    assertEquals(KUDOS_ACTIVITY_COMMENT_TYPE, templateContext.getPluginId());
    assertEquals(LANGUAGE, templateContext.getLanguage());
    assertEquals(KUDOS_MESSAGE, templateContext.get("MESSAGE"));
  }

}

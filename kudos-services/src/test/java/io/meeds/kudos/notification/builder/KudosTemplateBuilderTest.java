/**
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.kudos.notification.builder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.channel.template.TemplateProvider;
import org.exoplatform.commons.api.notification.model.ChannelKey;
import org.exoplatform.commons.api.notification.model.MessageInfo;
import org.exoplatform.commons.api.notification.model.NotificationInfo;
import org.exoplatform.commons.api.notification.plugin.NotificationPluginUtils;
import org.exoplatform.commons.api.notification.service.template.TemplateContext;
import org.exoplatform.commons.notification.template.TemplateUtils;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.TimeConvertUtils;
import org.exoplatform.social.common.xmlprocessor.XMLProcessor;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.notification.LinkProviderUtils;
import org.exoplatform.social.notification.Utils;
import org.exoplatform.social.notification.plugin.SocialNotificationUtils;

class KudosTemplateBuilderTest {

  /**
   * The key the content transformer of social reads the recipient from. It is
   * spelled out here on purpose: the test pins the contract between the two
   * modules, not this module's own constant.
   */
  private static final String           RECIPIENT_KEY    = "RECIPIENT";

  private static final String           RECIPIENT        = "recipient";

  private static final String           SENDER           = "sender-user";

  private static final String           LANGUAGE         = "fr";

  private static final String           PLUGIN_ID        = "KudosReceiverNotificationPlugin";

  private static final String           DOMAIN           = "https://domain.test";

  private static final String           RENDERED_BODY    = "rendered-body";

  private static final String           RENDERED_SUBJECT = "rendered-subject";

  private final List<TemplateContext>   renderedContexts = new ArrayList<>();

  private MockedStatic<NotificationPluginUtils> notificationPluginUtils;

  private MockedStatic<SocialNotificationUtils>  socialNotificationUtils;

  private MockedStatic<TimeConvertUtils>         timeConvertUtils;

  private MockedStatic<CommonsUtils>             commonsUtils;

  private MockedStatic<LinkProviderUtils>        linkProviderUtils;

  private MockedStatic<TemplateUtils>            templateUtils;

  private MockedStatic<Utils>                    socialUtils;

  private TemplateProvider                       templateProvider;

  private XMLProcessor                           xmlProcessor;

  @BeforeEach
  void setUp() {
    templateProvider = mock(TemplateProvider.class);
    when(templateProvider.getChannelKey()).thenReturn(ChannelKey.key("TEST_CHANNEL"));
    xmlProcessor = mock(XMLProcessor.class);
    when(xmlProcessor.process(any())).thenAnswer(invocation -> invocation.getArgument(0));

    notificationPluginUtils = mockStatic(NotificationPluginUtils.class);
    notificationPluginUtils.when(() -> NotificationPluginUtils.getLanguage(anyString())).thenReturn(LANGUAGE);
    socialNotificationUtils = mockStatic(SocialNotificationUtils.class);
    timeConvertUtils = mockStatic(TimeConvertUtils.class);
    commonsUtils = mockStatic(CommonsUtils.class);
    commonsUtils.when(CommonsUtils::getCurrentDomain).thenReturn(DOMAIN);
    linkProviderUtils = mockStatic(LinkProviderUtils.class);
    linkProviderUtils.when(() -> LinkProviderUtils.getRedirectUrl(anyString(), anyString())).thenReturn(DOMAIN + "/redirect");
    templateUtils = mockStatic(TemplateUtils.class);
    templateUtils.when(() -> TemplateUtils.processSubject(any(TemplateContext.class))).thenReturn(RENDERED_SUBJECT);
    templateUtils.when(() -> TemplateUtils.processGroovy(any(TemplateContext.class))).thenAnswer(invocation -> {
      renderedContexts.add(invocation.getArgument(0));
      return RENDERED_BODY;
    });

    Profile profile = mock(Profile.class);
    when(profile.getFullName()).thenReturn("Sender Name");
    Identity senderIdentity = mock(Identity.class);
    when(senderIdentity.getProfile()).thenReturn(profile);
    when(senderIdentity.getRemoteId()).thenReturn(SENDER);
    IdentityManager identityManager = mock(IdentityManager.class);
    when(identityManager.getOrCreateIdentity(eq(OrganizationIdentityProvider.NAME), eq(SENDER))).thenReturn(senderIdentity);
    socialUtils = mockStatic(Utils.class);
    socialUtils.when(Utils::getIdentityManager).thenReturn(identityManager);
  }

  @AfterEach
  void tearDown() {
    notificationPluginUtils.close();
    socialNotificationUtils.close();
    timeConvertUtils.close();
    commonsUtils.close();
    linkProviderUtils.close();
    templateUtils.close();
    socialUtils.close();
  }

  @Test
  void testMailTemplateContextNamesTheRecipient() {
    MessageInfo message = new KudosTemplateBuilder(templateProvider, false, xmlProcessor).makeMessage(notificationContext());

    assertEquals(RENDERED_BODY, message.getBody());
    assertEquals(RENDERED_SUBJECT, message.getSubject());
    assertRecipientNamed();
  }

  @Test
  void testPushTemplateContextNamesTheRecipient() {
    MessageInfo message = new KudosTemplateBuilder(templateProvider, true, xmlProcessor).makeMessage(notificationContext());

    assertEquals(RENDERED_BODY, message.getBody());
    assertEquals(DOMAIN, message.getSubject());
    assertRecipientNamed();
  }

  /**
   * Checks the context the template is processed with: it names the
   * notification's receiver (never its sender), and still carries the plugin
   * and the receiver's language.
   */
  private void assertRecipientNamed() {
    assertEquals(1, renderedContexts.size());
    TemplateContext templateContext = renderedContexts.get(0);
    assertEquals(RECIPIENT, templateContext.get(RECIPIENT_KEY), "The template context must name the receiver of the notification");
    assertEquals(PLUGIN_ID, templateContext.getPluginId());
    assertEquals(LANGUAGE, templateContext.getLanguage());
  }

  private NotificationContext notificationContext() {
    NotificationInfo notification = NotificationInfo.instance().key(PLUGIN_ID).setId("1");
    notification.setFrom(SENDER);
    notification.setTo(RECIPIENT);
    notification.with("SENDER_ID", SENDER);
    notification.with("RECEIVER_TYPE", "user");
    notification.with("KUDOS_ID", "5");
    notification.with("KUDOS_MESSAGE", "well done");
    NotificationContext notificationContext = mock(NotificationContext.class);
    when(notificationContext.getNotificationInfo()).thenReturn(notification);
    return notificationContext;
  }

}

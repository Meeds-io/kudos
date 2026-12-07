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
package io.meeds.kudos.notification.builder;

import static io.meeds.kudos.service.utils.Utils.*;

import java.util.Calendar;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;

import org.exoplatform.commons.api.notification.NotificationContext;
import org.exoplatform.commons.api.notification.channel.template.AbstractTemplateBuilder;
import org.exoplatform.commons.api.notification.channel.template.TemplateProvider;
import org.exoplatform.commons.api.notification.model.MessageInfo;
import org.exoplatform.commons.api.notification.model.NotificationInfo;
import org.exoplatform.commons.api.notification.service.template.TemplateContext;
import org.exoplatform.commons.notification.template.TemplateUtils;
import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.commons.utils.TimeConvertUtils;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.social.common.xmlprocessor.XMLProcessor;
import org.exoplatform.social.core.activity.model.ExoSocialActivity;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.processor.I18NActivityProcessor;
import org.exoplatform.social.core.service.LinkProvider;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.utils.MentionUtils;
import org.exoplatform.social.notification.LinkProviderUtils;
import org.exoplatform.social.notification.Utils;
import org.exoplatform.social.notification.plugin.SocialNotificationUtils;

public class KudosTemplateBuilder extends AbstractTemplateBuilder {

  private static final String ACTIVITY_PARAM = "ACTIVITY";

  /**
   * The key of the {@link TemplateContext} entry naming the user a rendered
   * notification is addressed to. The content links of the rich text a template
   * renders show the title of their target only for that user, and a restricted
   * label when the context names none. It holds the value of
   * {@code MailTemplateContentTransformerService.RECIPIENT_KEY}
   * (social-component-notification), which the transformer reads; it is a
   * literal so that this module compiles against a social release that does
   * not declare that constant.
   */
  private static final String RECIPIENT_KEY  = "RECIPIENT";

  private TemplateProvider templateProvider;

  private boolean          pushNotification;

  private XMLProcessor     xmlProcessor;

  public KudosTemplateBuilder(TemplateProvider templateProvider, boolean pushNotification , XMLProcessor xmlProcessor) {
    this.templateProvider = templateProvider;
    this.pushNotification = pushNotification;
    this.xmlProcessor = xmlProcessor;
  }

  @Override
  protected MessageInfo makeMessage(NotificationContext ctx) { // NOSONAR
    NotificationInfo notification = ctx.getNotificationInfo();
    String activityId = notification.getValueOwnerParameter(SocialNotificationUtils.ACTIVITY_ID.getKey());
    ExoSocialActivity activity = null;
    if (StringUtils.isNotBlank(activityId) && !StringUtils.equals(activityId, "0")) {
      activity = Utils.getActivityManager().getActivity(ACTIVITY_COMMENT_ID_PREFIX + activityId);
      if (activity == null) {
        activity = Utils.getActivityManager().getActivity(activityId);
      }
    }

    String pluginId = notification.getKey().getId();
    String language = getLanguage(notification);
    TemplateContext templateContext =
                                    TemplateContext.newChannelInstance(this.templateProvider.getChannelKey(), pluginId, language);
    templateContext.put(RECIPIENT_KEY, notification.getTo());

    SocialNotificationUtils.addFooterAndFirstName(notification.getTo(), templateContext);

    Calendar cal = Calendar.getInstance();
    cal.setTimeInMillis(notification.getLastModifiedDate());
    templateContext.put("NOTIFICATION_ID", notification.getId());
    templateContext.put("LAST_UPDATED_TIME",
                        TimeConvertUtils.convertXTimeAgoByTimeServer(cal.getTime(),
                                                                     "EE, dd yyyy",
                                                                     Locale.of(language),
                                                                     TimeConvertUtils.YEAR));

    Identity senderIdentity = Utils.getIdentityManager()
                                   .getOrCreateIdentity(OrganizationIdentityProvider.NAME,
                                                        notification.getValueOwnerParameter("SENDER_ID"));
    String receiverType = notification.getValueOwnerParameter("RECEIVER_TYPE");
    if (SPACE_ACCOUNT_TYPE.equals(receiverType)) {
      String receiverId = notification.getValueOwnerParameter("RECEIVER_ID");
      Space space = getSpace(receiverId);
      if (space != null) {
        templateContext.put("SPACE", space.getDisplayName());
        templateContext.put("SPACE_URL", CommonsUtils.getCurrentDomain() + LinkProvider.getSpaceUri(space.getPrettyName()));
      }
      templateContext.put("IS_SPACE_RECEIVER", "true");
    } else {
      templateContext.put("IS_SPACE_RECEIVER", "false");
    }

    templateContext.put("USER", senderIdentity.getProfile().getFullName());
    templateContext.put("AVATAR",
                        senderIdentity.getProfile().getAvatarUrl() != null ? senderIdentity.getProfile().getAvatarUrl()
                                                                           : LinkProvider.PROFILE_DEFAULT_AVATAR_URL);
    templateContext.put("KUDOS_ID", notification.getValueOwnerParameter("KUDOS_ID"));
    String message = notification.getValueOwnerParameter("KUDOS_MESSAGE");
    message = (String)xmlProcessor.process(message);
    if (StringUtils.isBlank(message)) {
      message = "";
    }
    templateContext.put("KUDOS_MESSAGE", message);
    String title = "";
    String notificationURL = CommonsUtils.getCurrentDomain();

    String imagePlaceHolder = SocialNotificationUtils.getImagePlaceHolder(language);
    if (activity != null) {
      title = " : " + SocialNotificationUtils.processImageTitle(activity.getTitle(), imagePlaceHolder);
      if (activity.isComment() && StringUtils.isNotBlank(activity.getParentCommentId())) {
        notificationURL = LinkProviderUtils.getRedirectUrl("view_full_activity_highlight_comment_reply",
                                                           activity.getParentId() + "-" + activity.getParentCommentId() + "-"
                                                               + activity.getId());
      } else if (activity.isComment()) {
        notificationURL = LinkProviderUtils.getRedirectUrl("view_full_activity_highlight_comment",
                                                           activity.getParentId() + "-" + activity.getId());
      } else {
        notificationURL = LinkProviderUtils.getRedirectUrl("view_full_activity", activity.getId());
      }
    }

    templateContext.put("SUBJECT", title);
    templateContext.put("PROFILE_URL", LinkProviderUtils.getRedirectUrl("user", senderIdentity.getRemoteId()));
    templateContext.put("VIEW_FULL_DISCUSSION_ACTION_URL", notificationURL);

    MessageInfo messageInfo = new MessageInfo();
    if (pushNotification) {
      messageInfo.subject(notificationURL);
    } else {
      messageInfo.subject(TemplateUtils.processSubject(templateContext));
    }
    // body construction must be made after subject building
    if (activity != null) {
      if (StringUtils.isNotBlank(activity.getParentCommentId())) {
        String parentCommentTitle = getActivityTitle(activity.getParentCommentId(), language);
        templateContext.put(ACTIVITY_PARAM, parentCommentTitle);
      } else if (StringUtils.isNotBlank(activity.getParentId())) {
        String parentActivityTitle = getActivityTitle(activity.getParentId(), language);
        templateContext.put(ACTIVITY_PARAM, parentActivityTitle);
      } else {
        templateContext.put(ACTIVITY_PARAM, "");
      }
      messageInfo.body(TemplateUtils.processGroovy(templateContext));
    } else {
      templateContext.put(ACTIVITY_PARAM, "");
      messageInfo.body(TemplateUtils.processGroovy(templateContext));
    }
    ctx.setException(templateContext.getException());
    return messageInfo.end();
  }

  protected ExoSocialActivity getI18N(ExoSocialActivity activity, Locale locale) {
    I18NActivityProcessor i18NActivityProcessor = PortalContainer.getInstance()
                                                                 .getComponentInstanceOfType(I18NActivityProcessor.class);
    if (activity.getTitleId() != null) {
      activity = i18NActivityProcessor.process(activity, locale);
    }
    return activity;
  }

  private String getActivityTitle(String activityId, String language) {
    return MentionUtils.substituteRoleWithLocale(Utils.getActivityManager().getActivityTitle(activityId),
                                                 Locale.forLanguageTag(language));
  }

}

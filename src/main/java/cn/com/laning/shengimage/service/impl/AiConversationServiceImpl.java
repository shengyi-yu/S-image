package cn.com.laning.shengimage.service.impl;

import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.manager.AiAgentClient;
import cn.com.laning.shengimage.mapper.AiConversationMapper;
import cn.com.laning.shengimage.mapper.AiMessageMapper;
import cn.com.laning.shengimage.model.dto.ai.AiHistoryMessage;
import cn.com.laning.shengimage.model.entity.AiConversation;
import cn.com.laning.shengimage.model.entity.AiMessage;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AiConversationDetailVO;
import cn.com.laning.shengimage.model.vo.AiConversationVO;
import cn.com.laning.shengimage.model.vo.AiMessageVO;
import cn.com.laning.shengimage.service.AiConversationService;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AiConversationServiceImpl extends ServiceImpl<AiConversationMapper, AiConversation>
        implements AiConversationService {

    private static final int SUMMARY_TRIGGER_COUNT = 30;
    private static final int SUMMARY_KEEP_RECENT = 20;

    @Resource
    private AiMessageMapper aiMessageMapper;

    @Resource
    private AiAgentClient aiAgentClient;

    @Override
    public AiConversation createConversation(User loginUser, String title) {
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        AiConversation conversation = new AiConversation();
        conversation.setUserId(loginUser.getId());
        conversation.setTitle(StrUtil.blankToDefault(StrUtil.trim(title), "新对话"));
        conversation.setCreateTime(new Date());
        conversation.setUpdateTime(new Date());
        ThrowUtils.throwIf(!this.save(conversation), ErrorCode.OPERATION_ERROR, "创建会话失败");
        return conversation;
    }

    @Override
    public AiConversation getOwnedConversation(Long conversationId, User loginUser) {
        ThrowUtils.throwIf(conversationId == null || conversationId <= 0,
                ErrorCode.PARAMS_ERROR, "会话 id 不合法");
        AiConversation conversation = this.getById(conversationId);
        ThrowUtils.throwIf(conversation == null, ErrorCode.NOT_FOUND_ERROR, "会话不存在");
        ThrowUtils.throwIf(loginUser == null || !conversation.getUserId().equals(loginUser.getId()),
                ErrorCode.NO_AUTH_ERROR, "无权访问该会话");
        return conversation;
    }

    @Override
    public List<AiConversationVO> listConversations(User loginUser) {
        List<AiConversation> conversations = this.lambdaQuery()
                .eq(AiConversation::getUserId, loginUser.getId())
                .orderByDesc(AiConversation::getUpdateTime)
                .list();
        if (conversations.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> conversationIds = conversations.stream()
                .map(AiConversation::getId)
                .collect(Collectors.toList());
        List<AiMessage> messages = aiMessageMapper.selectList(
                new LambdaQueryWrapper<AiMessage>()
                        .in(AiMessage::getConversationId, conversationIds)
                        .in(AiMessage::getRole, "user", "assistant")
                        .orderByDesc(AiMessage::getId));
        Map<Long, String> lastMessageMap = new HashMap<>();
        for (AiMessage message : messages) {
            lastMessageMap.putIfAbsent(message.getConversationId(), message.getContent());
        }

        List<AiConversationVO> result = new ArrayList<>();
        for (AiConversation conversation : conversations) {
            AiConversationVO vo = new AiConversationVO();
            vo.setId(conversation.getId());
            vo.setTitle(conversation.getTitle());
            vo.setSummary(conversation.getSummary());
            vo.setCreateTime(conversation.getCreateTime());
            vo.setUpdateTime(conversation.getUpdateTime());
            vo.setLastMessage(StrUtil.maxLength(
                    StrUtil.nullToEmpty(lastMessageMap.get(conversation.getId())), 80));
            result.add(vo);
        }
        return result;
    }

    @Override
    public AiConversationDetailVO getConversationDetail(Long conversationId, User loginUser) {
        AiConversation conversation = getOwnedConversation(conversationId, loginUser);
        List<AiMessage> messages = aiMessageMapper.selectList(
                new LambdaQueryWrapper<AiMessage>()
                        .eq(AiMessage::getConversationId, conversationId)
                        .orderByAsc(AiMessage::getId));

        AiConversationVO conversationVO = new AiConversationVO();
        conversationVO.setId(conversation.getId());
        conversationVO.setTitle(conversation.getTitle());
        conversationVO.setSummary(conversation.getSummary());
        conversationVO.setCreateTime(conversation.getCreateTime());
        conversationVO.setUpdateTime(conversation.getUpdateTime());

        AiConversationDetailVO detail = new AiConversationDetailVO();
        detail.setConversation(conversationVO);
        detail.setMessages(messages.stream().map(AiMessageVO::objToVo).collect(Collectors.toList()));
        return detail;
    }

    @Override
    public void deleteConversation(Long conversationId, User loginUser) {
        AiConversation conversation = getOwnedConversation(conversationId, loginUser);
        aiMessageMapper.delete(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversationId));
        ThrowUtils.throwIf(!this.removeById(conversation.getId()),
                ErrorCode.OPERATION_ERROR, "删除会话失败");
    }

    @Override
    public AiMessage saveMessage(AiConversation conversation,
                                 String role,
                                 String content,
                                 String messageType,
                                 String extraJson) {
        AiMessage message = new AiMessage();
        message.setConversationId(conversation.getId());
        message.setRole(role);
        message.setContent(content);
        message.setMessageType(StrUtil.blankToDefault(messageType, "text"));
        message.setExtraJson(extraJson);
        message.setCreateTime(new Date());
        aiMessageMapper.insert(message);

        AiConversation update = new AiConversation();
        update.setId(conversation.getId());
        update.setUpdateTime(new Date());
        if ("user".equals(role) && "新对话".equals(conversation.getTitle())) {
            update.setTitle(StrUtil.maxLength(content.trim(), 30));
            conversation.setTitle(update.getTitle());
        }
        this.updateById(update);
        return message;
    }

    @Override
    public List<AiHistoryMessage> getRecentHistory(AiConversation conversation, int limit) {
        LambdaQueryWrapper<AiMessage> wrapper = new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversation.getId())
                .in(AiMessage::getRole, "user", "assistant");
        if (conversation.getSummaryUntilMessageId() != null) {
            wrapper.gt(AiMessage::getId, conversation.getSummaryUntilMessageId());
        }
        List<AiMessage> messages = aiMessageMapper.selectList(
                wrapper.orderByDesc(AiMessage::getId).last("LIMIT " + Math.max(1, limit)));
        Collections.reverse(messages);
        return messages.stream()
                .map(message -> new AiHistoryMessage(message.getRole(), message.getContent()))
                .collect(Collectors.toList());
    }

    @Override
    public String getSummary(AiConversation conversation) {
        return conversation.getSummary();
    }

    @Async
    @Override
    public void refreshSummaryIfNeeded(Long conversationId, Long userId) {
        try {
            User user = new User();
            user.setId(userId);
            AiConversation conversation = getOwnedConversation(conversationId, user);
            List<AiMessage> messages = aiMessageMapper.selectList(
                    new LambdaQueryWrapper<AiMessage>()
                            .eq(AiMessage::getConversationId, conversationId)
                            .in(AiMessage::getRole, "user", "assistant")
                            .orderByAsc(AiMessage::getId));
            if (messages.size() <= SUMMARY_TRIGGER_COUNT) {
                return;
            }

            int boundaryIndex = messages.size() - SUMMARY_KEEP_RECENT - 1;
            AiMessage boundary = messages.get(boundaryIndex);
            if (conversation.getSummaryUntilMessageId() != null
                    && boundary.getId() <= conversation.getSummaryUntilMessageId()) {
                return;
            }

            List<AiHistoryMessage> toSummarize = messages.stream()
                    .filter(message -> conversation.getSummaryUntilMessageId() == null
                            || message.getId() > conversation.getSummaryUntilMessageId())
                    .filter(message -> message.getId() <= boundary.getId())
                    .map(message -> new AiHistoryMessage(message.getRole(), message.getContent()))
                    .collect(Collectors.toList());
            if (CollUtil.isEmpty(toSummarize)) {
                return;
            }

            String newSummary = aiAgentClient.summarize(conversation.getSummary(), toSummarize);
            if (StrUtil.isBlank(newSummary)) {
                return;
            }
            AiConversation update = new AiConversation();
            update.setId(conversationId);
            update.setSummary(newSummary);
            update.setSummaryUntilMessageId(boundary.getId());
            this.updateById(update);
        } catch (Exception e) {
            log.warn("刷新 AI 会话摘要失败, conversationId = {}", conversationId, e);
        }
    }
}

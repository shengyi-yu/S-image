package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.model.dto.ai.AiHistoryMessage;
import cn.com.laning.shengimage.model.entity.AiConversation;
import cn.com.laning.shengimage.model.entity.AiMessage;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AiConversationDetailVO;
import cn.com.laning.shengimage.model.vo.AiConversationVO;

import java.util.List;

public interface AiConversationService {

    AiConversation createConversation(User loginUser, String title);

    AiConversation getOwnedConversation(Long conversationId, User loginUser);

    List<AiConversationVO> listConversations(User loginUser);

    AiConversationDetailVO getConversationDetail(Long conversationId, User loginUser);

    void deleteConversation(Long conversationId, User loginUser);

    AiMessage saveMessage(AiConversation conversation,
                          String role,
                          String content,
                          String messageType,
                          String extraJson);

    List<AiHistoryMessage> getRecentHistory(AiConversation conversation, int limit);

    String getSummary(AiConversation conversation);

    void refreshSummaryIfNeeded(Long conversationId, Long userId);
}

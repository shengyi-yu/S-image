package cn.com.laning.shengimage.controller;

import cn.com.laning.shengimage.annotation.AuthCheck;
import cn.com.laning.shengimage.common.BaseResponse;
import cn.com.laning.shengimage.common.DeleteRequest;
import cn.com.laning.shengimage.common.ResultUtils;
import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.manager.AiAgentClient;
import cn.com.laning.shengimage.model.dto.ai.AiChatConfirmRequest;
import cn.com.laning.shengimage.model.dto.ai.AiChatRequest;
import cn.com.laning.shengimage.model.dto.ai.AiConversationAddRequest;
import cn.com.laning.shengimage.model.dto.ai.AiHistoryMessage;
import cn.com.laning.shengimage.model.entity.AiConversation;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AiChatResultVO;
import cn.com.laning.shengimage.model.vo.AiConversationDetailVO;
import cn.com.laning.shengimage.model.vo.AiConversationVO;
import cn.com.laning.shengimage.service.AiConversationService;
import cn.com.laning.shengimage.service.UserService;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * AI 助手接口
 * 设计：聊天收口到 Java（前端只认识 8123），由 Java 代理调用 Python 端，
 * 这样 AI 额度有登录保护、后续可加限流/审计，Python 端保持纯粹算法服务。
 */
@Slf4j
@RestController
@RequestMapping("/ai")
public class AiController {

    @Resource
    private AiAgentClient aiAgentClient;

    @Resource
    private UserService userService;

    @Resource
    private AiConversationService aiConversationService;

    /**
     * AI 对话
     * 需要登录（@AuthCheck 默认角色即强制要求登录，保护 AI 额度）
     */
    @PostMapping("/chat")
    @AuthCheck
    public BaseResponse<AiChatResultVO> chat(@RequestBody AiChatRequest request,
                                             HttpServletRequest httpServletRequest) {
        // 校验参数
        ThrowUtils.throwIf(request == null || request.getMessage() == null || request.getMessage().trim().isEmpty(),
                ErrorCode.PARAMS_ERROR, "消息不能为空");
        // 确保登录用户存在（@AuthCheck 已要求登录）
        User loginUser = userService.getLoginUser(httpServletRequest);
        AiConversation conversation = resolveConversation(request.getConversationId(), loginUser);
        List<AiHistoryMessage> history = aiConversationService.getRecentHistory(conversation, 20);
        String summary = aiConversationService.getSummary(conversation);

        aiConversationService.saveMessage(
                conversation, "user", request.getMessage().trim(), "text", null);
        AiChatResultVO result = aiAgentClient.chat(
                request.getMessage(),
                String.valueOf(conversation.getId()),
                loginUser.getId(),
                history,
                summary);
        if (result == null) {
            aiConversationService.saveMessage(
                    conversation, "assistant", "AI 服务暂时不可用，请稍后重试", "error", null);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "AI 服务暂时不可用，请稍后重试");
        }
        result.setConversationId(conversation.getId());
        String extraJson = JSONUtil.toJsonStr(result);
        aiConversationService.saveMessage(
                conversation,
                "assistant",
                result.getReply(),
                result.isNeedConfirm() ? "confirmation" : "text",
                extraJson);
        aiConversationService.refreshSummaryIfNeeded(conversation.getId(), loginUser.getId());
        return ResultUtils.success(result);
    }

    /**
     * 确认或拒绝 AI 发起的危险操作。
     */
    @PostMapping("/chat/confirm")
    @AuthCheck
    public BaseResponse<AiChatResultVO> confirm(@RequestBody AiChatConfirmRequest request,
                                                HttpServletRequest httpServletRequest) {
        ThrowUtils.throwIf(request == null || request.getApproved() == null
                        || request.getConversationId() == null,
                ErrorCode.PARAMS_ERROR, "必须明确确认或拒绝");
        User loginUser = userService.getLoginUser(httpServletRequest);
        AiConversation conversation = aiConversationService.getOwnedConversation(
                request.getConversationId(), loginUser);
        aiConversationService.saveMessage(
                conversation,
                "user",
                request.getApproved() ? "确认执行" : "取消操作",
                "confirmation",
                null);
        AiChatResultVO result = aiAgentClient.confirm(
                String.valueOf(conversation.getId()), loginUser.getId(), request.getApproved());
        ThrowUtils.throwIf(result == null, ErrorCode.SYSTEM_ERROR, "AI 服务暂时不可用，请稍后重试");
        result.setConversationId(conversation.getId());
        aiConversationService.saveMessage(
                conversation, "assistant", result.getReply(), "text", JSONUtil.toJsonStr(result));
        aiConversationService.refreshSummaryIfNeeded(conversation.getId(), loginUser.getId());
        return ResultUtils.success(result);
    }

    @PostMapping("/conversation/add")
    @AuthCheck
    public BaseResponse<Long> addConversation(@RequestBody(required = false) AiConversationAddRequest request,
                                              HttpServletRequest httpServletRequest) {
        User loginUser = userService.getLoginUser(httpServletRequest);
        AiConversation conversation = aiConversationService.createConversation(
                loginUser, request == null ? null : request.getTitle());
        return ResultUtils.success(conversation.getId());
    }

    @PostMapping("/conversation/list")
    @AuthCheck
    public BaseResponse<List<AiConversationVO>> listConversations(HttpServletRequest request) {
        return ResultUtils.success(aiConversationService.listConversations(
                userService.getLoginUser(request)));
    }

    @PostMapping("/conversation/get")
    @AuthCheck
    public BaseResponse<AiConversationDetailVO> getConversation(@RequestBody DeleteRequest request,
                                                                HttpServletRequest httpServletRequest) {
        ThrowUtils.throwIf(request == null || request.getId() == null,
                ErrorCode.PARAMS_ERROR, "会话 id 不能为空");
        return ResultUtils.success(aiConversationService.getConversationDetail(
                request.getId(), userService.getLoginUser(httpServletRequest)));
    }

    @PostMapping("/conversation/delete")
    @AuthCheck
    public BaseResponse<Boolean> deleteConversation(@RequestBody DeleteRequest request,
                                                    HttpServletRequest httpServletRequest) {
        ThrowUtils.throwIf(request == null || request.getId() == null,
                ErrorCode.PARAMS_ERROR, "会话 id 不能为空");
        aiConversationService.deleteConversation(
                request.getId(), userService.getLoginUser(httpServletRequest));
        return ResultUtils.success(true);
    }

    private AiConversation resolveConversation(Long conversationId, User loginUser) {
        if (conversationId == null) {
            return aiConversationService.createConversation(loginUser, null);
        }
        return aiConversationService.getOwnedConversation(conversationId, loginUser);
    }
}

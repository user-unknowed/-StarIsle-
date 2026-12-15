package com.starisle.controller;

import com.starisle.consent.ConsentScope;
import com.starisle.dto.ApiResponse;
import com.starisle.dto.response.ChildBindingResponse;
import com.starisle.entity.ParentStudentBinding;
import com.starisle.service.ConsentService;
import com.starisle.service.ParentService;
import com.starisle.utils.JwtUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 家长端孩子列表接口测试
 * 覆盖“存在待授权绑定”时列表仍可访问、且未授权项不返回心情与风险字段的行为。
 */
@ExtendWith(MockitoExtension.class)
class ParentControllerTest {

    /** 家长业务服务 Mock */
    @Mock
    private ParentService parentService;

    /** 同意服务 Mock */
    @Mock
    private ConsentService consentService;

    /** JWT 工具类 Mock */
    @Mock
    private JwtUtil jwtUtil;

    /**
     * 每个用例结束后清理安全上下文，避免登录态串扰
     */
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /**
     * 存在未授权绑定（家长尚未确认授权，或学生尚未同意）时，
     * 列表接口仍需返回全部绑定，使家长能继续发起授权；
     * 同时未授权项不得回传最新心情、风险等级等学生个人数据。
     */
    @Test
    @DisplayName("孩子列表：待授权项不阻塞列表，且屏蔽心情与风险")
    void getChildrenKeepsPendingBindingVisibleAndMasked() {
        // 模拟已登录家长
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("parent1", null, List.of()));

        ParentStudentBinding authorized = ParentStudentBinding.builder()
                .id("b1")
                .parentId("parent1")
                .studentId("s1")
                .studentNickname("小明")
                .authorized(true)
                .latestMood(2)
                .riskLevel("yellow")
                .build();
        ParentStudentBinding pending = ParentStudentBinding.builder()
                .id("b2")
                .parentId("parent1")
                .studentId("s2")
                .studentNickname("小红")
                .authorized(false)
                .latestMood(1)
                .riskLevel("red")
                .build();

        when(parentService.getChildren("parent1")).thenReturn(List.of(authorized, pending));
        when(consentService.isActive("s1", ConsentScope.GUARDIAN_MOOD_VIEW.name())).thenReturn(true);
        when(consentService.isActive("s2", ConsentScope.GUARDIAN_MOOD_VIEW.name())).thenReturn(false);

        ParentController controller = new ParentController(parentService, jwtUtil, consentService);
        ResponseEntity<ApiResponse<List<ChildBindingResponse>>> response = controller.getChildren();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<ChildBindingResponse> data = response.getBody().getData();
        assertEquals(2, data.size());

        // 已授权且已同意的孩子：保留完整数据
        ChildBindingResponse first = data.get(0);
        assertEquals("b1", first.getId());
        assertEquals(Integer.valueOf(2), first.getLatestMood());
        assertEquals("yellow", first.getRiskLevel());

        // 待授权孩子：仍然返回绑定 ID 以支持授权操作，但心情与风险被脱敏
        ChildBindingResponse second = data.get(1);
        assertEquals("b2", second.getId());
        assertEquals(Boolean.FALSE, second.getAuthorized());
        assertNull(second.getLatestMood());
        assertNull(second.getRiskLevel());

        // 列表接口不再抛出同意门禁异常（否则家长无法获取 bindingId 发起授权）
        verify(consentService, never())
                .requireGuardianView(anyString(), anyBoolean(), any(), anyString(), anyMap());
    }
}

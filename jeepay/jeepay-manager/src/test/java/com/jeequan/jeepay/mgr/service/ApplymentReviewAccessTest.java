package com.jeequan.jeepay.mgr.service;

import com.jeequan.jeepay.core.entity.SysUser;
import com.jeequan.jeepay.core.model.security.JeeUserDetails;
import com.jeequan.jeepay.service.impl.SysRoleEntRelaService;
import com.jeequan.jeepay.service.impl.SysUserService;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApplymentReviewAccessTest {
    final SysUserService users=mock(SysUserService.class);
    final SysRoleEntRelaService roles=mock(SysRoleEntRelaService.class);
    final ApplymentReviewAccess access=new ApplymentReviewAccess(users,roles);
    SysUser current;
    @BeforeEach void login() {
        current=new SysUser().setSysUserId(9L).setSysType("MGR").setState((byte)1).setIsAdmin((byte)1);
        JeeUserDetails cached=new JeeUserDetails(current,"unused");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(cached,null,List.of()));
        when(users.getById(9L)).thenReturn(current);
        when(roles.selectEntIdsByUserId(9L,(byte)1,"MGR")).thenReturn(List.of());
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void newlyGrantedReviewWorksEvenWhenSessionDoesNotContainTheNewAuthority() {
        when(roles.selectEntIdsByUserId(9L,(byte)1,"MGR")).thenReturn(List.of("ENT_MCH_APPLYMENT_REVIEW"));
        assertTrue(access.allowed());
    }
    @Test void noAutomaticGrantForAdministratorsWhenPermissionIsNotEnabledOrHasBeenRevoked() {
        assertFalse(access.allowed());
        SysUser fresh=new SysUser().setSysUserId(9L).setSysType("MGR").setState((byte)1).setIsAdmin((byte)0);
        when(users.getById(9L)).thenReturn(fresh);
        when(roles.selectEntIdsByUserId(9L,(byte)0,"MGR")).thenReturn(List.of());
        assertFalse(access.allowed());verify(roles).selectEntIdsByUserId(9L,(byte)0,"MGR");
    }
    @Test void disabledRemovedMerchantAndAnonymousUsersCannotReview() {
        current.setState((byte)0);assertFalse(access.allowed());
        current.setState((byte)1).setSysType("MCH");assertFalse(access.allowed());
        current.setSysType("MGR");when(users.getById(9L)).thenReturn(null);assertFalse(access.allowed());
        SecurityContextHolder.clearContext();assertFalse(access.allowed());
    }
}

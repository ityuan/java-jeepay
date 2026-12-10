package com.jeequan.jeepay.mgr.service;

import com.jeequan.jeepay.core.constants.CS;
import com.jeequan.jeepay.core.model.security.JeeUserDetails;
import com.jeequan.jeepay.service.impl.SysRoleEntRelaService;
import com.jeequan.jeepay.service.impl.SysUserService;
import org.springframework.stereotype.Service;

/** 审核权限以当前数据库授权为准，不依赖增加权限前创建的登录会话。 */
@Service("applymentReviewAccess")
public class ApplymentReviewAccess {
    private final SysUserService users;
    private final SysRoleEntRelaService roles;
    public ApplymentReviewAccess(SysUserService users,SysRoleEntRelaService roles) {this.users=users;this.roles=roles;}
    public boolean allowed() {
        JeeUserDetails principal=JeeUserDetails.getCurrentUserDetails();
        if(principal==null||principal.getSysUser()==null||!CS.SYS_TYPE.MGR.equals(principal.getSysUser().getSysType()))return false;
        var user=users.getById(principal.getSysUser().getSysUserId());
        if(user==null||!CS.SYS_TYPE.MGR.equals(user.getSysType())||!Byte.valueOf((byte)1).equals(user.getState()))return false;
        return roles.selectEntIdsByUserId(user.getSysUserId(),user.getIsAdmin(),CS.SYS_TYPE.MGR).contains("ENT_MCH_APPLYMENT_REVIEW");
    }
}

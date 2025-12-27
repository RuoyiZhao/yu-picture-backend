package com.yupi.yupicturebackend.model.dto.spaceuser;

import lombok.Data;

import java.io.Serializable;

/**
 * 空间用户创建请求
 */
@Data
public class SpaceUserAddRequest implements Serializable {
    private static final long serialVersionUID = 2658393981904755238L;

    /**
     * 空间 id
     */
    private Long spaceId;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 空间角色：viewer/ editor/ admin
     */
    private String spaceRole;
}

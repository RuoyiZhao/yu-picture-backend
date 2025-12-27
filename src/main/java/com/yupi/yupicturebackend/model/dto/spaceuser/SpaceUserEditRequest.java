package com.yupi.yupicturebackend.model.dto.spaceuser;

import lombok.Data;

import java.io.Serializable;

/**
 * 空间用户编辑请求
 */
@Data
public class SpaceUserEditRequest implements Serializable {

    private static final long serialVersionUID = 3816589254050441392L;

    /**
     * id
     */
    private Long id;

    /**
     * 空间角色
     */
    private String spaceRole;

}

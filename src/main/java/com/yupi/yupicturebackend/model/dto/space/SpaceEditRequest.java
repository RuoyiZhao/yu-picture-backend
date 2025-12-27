package com.yupi.yupicturebackend.model.dto.space;

import lombok.Data;

import java.io.Serializable;


/**
 * 编辑空间请求
 */
@Data
public class SpaceEditRequest implements Serializable {

    private static final long serialVersionUID = -5684179743420352013L;


    /**
     * 空间id
     */
    private Long id;

    /**
     * 空间名称
     */
    private String spaceName;


}

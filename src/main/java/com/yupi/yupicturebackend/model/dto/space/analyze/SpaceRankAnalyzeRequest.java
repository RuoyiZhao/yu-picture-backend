package com.yupi.yupicturebackend.model.dto.space.analyze;

import lombok.Data;

import java.io.Serializable;

/**
 * 空间使用排行分析（仅管理员）
 */
@Data
public class SpaceRankAnalyzeRequest implements Serializable {


    private static final long serialVersionUID = -105380605231046458L;

    /**
     * 排名前 10 的空间
     */
    private Integer topN = 10;
}

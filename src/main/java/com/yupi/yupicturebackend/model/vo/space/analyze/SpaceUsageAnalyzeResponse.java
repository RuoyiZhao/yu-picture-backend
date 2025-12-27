package com.yupi.yupicturebackend.model.vo.space.analyze;

import lombok.Data;

import java.io.Serializable;


/**
 * 空间资源使用分析响应类
 */
@Data
public class SpaceUsageAnalyzeResponse implements Serializable {

    private static final long serialVersionUID = 6262546058825274299L;


    private Long usedSize;

    private Long maxSize;

    private Double sizeUsageRatio;

    private Long usedCount;

    private Long maxCount;

    private Double countUsageRatio;




}

package com.yupi.yupicturebackend.api.imagesearch.bingsearch;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.http.HttpStatus;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.yupi.yupicturebackend.api.imagesearch.model.ImageSearchResult;
import com.yupi.yupicturebackend.exception.BusinessException;
import com.yupi.yupicturebackend.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;


@Slf4j
@Component
public class ImageSearchByBing {

    public  static List<ImageSearchResult> getSearchResultUrl(String imageUrl) {

        if (imageUrl == null || imageUrl.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "图片 URL 不能为空");
        }

        // SerpApi 接口地址
        String url = "https://serpapi.com/search.json";

        try {
            // 发送 GET 请求
            HttpResponse httpResponse = HttpRequest.get(url)
                    .form("engine", "bing_reverse_image") // 可选: google_lens, google_reverse_image 等
                    .form("image_url", imageUrl)
                    .form("api_key", "22c832d4e735522e430b1dd19ca1ba3aad635c7d81e99fc67381729b867a002b")
                    .timeout(10000) // 第三方 API 建议超时时间设为 8~10 秒
                    .execute();

            if (httpResponse.getStatus() != HttpStatus.HTTP_OK) {
                log.error("调用 SerpApi 失败, HTTP状态码: {}, 响应体: {}", httpResponse.getStatus(), httpResponse.body());
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "搜图接口服务异常");
            }

            String body = httpResponse.body();
            //log.info("SerpApi 响应 body: {}", body);
            JSONObject jsonObject = JSONUtil.parseObj(body);

            // 校验 SerpApi 接口层面的错误返回
            if (jsonObject.containsKey("error")) {
                String errorMsg = jsonObject.getStr("error");
                log.error("SerpApi 返回错误信息: {}", errorMsg);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "搜图接口失败: " + errorMsg);
            }

//            // 1. 获取 Google Lens 结果页面的完整链接
//            JSONObject searchMetadata = jsonObject.getJSONObject("search_metadata");
//            if (searchMetadata != null && searchMetadata.containsKey("bing_reverse_image_url")) {
//                String searchResultUrl = searchMetadata.getStr("bing_reverse_image_url");
//                log.info("成功获取搜图结果页 URL: {}", searchResultUrl);
//                return searchResultUrl;
//            }

            // 解析 related_content 数组
            JSONArray visualMatches = jsonObject.getJSONArray("related_content");
            List<ImageSearchResult> resultList = new ArrayList<>();

            if (visualMatches != null && !visualMatches.isEmpty()) {
                for (int i = 0; i < visualMatches.size(); i++) {
                    JSONObject matchItem = visualMatches.getJSONObject(i);

                    // 提取图片缩略图地址 (thumbnail) 和 来源网页地址 (link)
                    String thumbnail = matchItem.getStr("thumbnail");
                    String link = matchItem.getStr("link");

                    // 过滤掉无效数据
                    if (thumbnail != null || link != null) {
                        ImageSearchResult item = new ImageSearchResult();
                        item.setThumbUrl(thumbnail);
                        item.setFromUrl(link);
                        resultList.add(item);
                    }
                }
            }

            if (resultList.isEmpty()) {
                log.warn("未能找到与该图片相似的结果, imageUrl: {}", imageUrl);
            }

            return resultList;

            //throw new BusinessException(ErrorCode.SYSTEM_ERROR, "未返回有效的搜图结果页面地址");

        } catch (Exception e) {
            log.error("调用以图搜图接口发生异常, imageUrl: {}", imageUrl, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "以图搜图服务调用失败");
        }
    }
}

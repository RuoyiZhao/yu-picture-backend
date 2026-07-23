package com.yupi.yupicturebackend.config;


import com.google.common.util.concurrent.ThreadFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;


/**
 * 定义线程池，供批量上传图片使用
 */
@Configuration
public class ThreadPoolConfig {

    @Bean
    public ExecutorService pictureUploadExecutor() {

        return new ThreadPoolExecutor(
                5,
                10,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingDeque<>(100),
                new ThreadFactoryBuilder().setNameFormat("picture-upload-%d").build(),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
    }
}

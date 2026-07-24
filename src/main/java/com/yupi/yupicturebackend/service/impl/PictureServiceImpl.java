package com.yupi.yupicturebackend.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.yupi.yupicturebackend.api.aliyunai.AliyunAiApi;
import com.yupi.yupicturebackend.api.aliyunai.model.CreateOutPaintingTaskRequest;
import com.yupi.yupicturebackend.api.aliyunai.model.CreateOutPaintingTaskResponse;
import com.yupi.yupicturebackend.exception.BusinessException;
import com.yupi.yupicturebackend.exception.ErrorCode;
import com.yupi.yupicturebackend.exception.ThrowUtils;
import com.yupi.yupicturebackend.manager.FileManager;
import com.yupi.yupicturebackend.manager.upload.FilePictureUpload;
import com.yupi.yupicturebackend.manager.upload.PictureUploadTemplate;
import com.yupi.yupicturebackend.manager.upload.UrlPictureUpload;
import com.yupi.yupicturebackend.model.dto.file.UploadPictureResult;
import com.yupi.yupicturebackend.model.dto.picture.*;
import com.yupi.yupicturebackend.model.entity.Picture;
import com.yupi.yupicturebackend.model.entity.Space;
import com.yupi.yupicturebackend.model.entity.User;
import com.yupi.yupicturebackend.model.enums.PictureReviewStatusEnum;
import com.yupi.yupicturebackend.model.vo.PictureVO;
import com.yupi.yupicturebackend.model.vo.UserVO;
import com.yupi.yupicturebackend.service.PictureService;
import com.yupi.yupicturebackend.mapper.PictureMapper;
import com.yupi.yupicturebackend.service.SpaceService;
import com.yupi.yupicturebackend.service.UserService;
import com.yupi.yupicturebackend.utils.ColorSimilarUtils;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.awt.*;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

/**
* @author royzhao
* @description 针对表【picture(图片)】的数据库操作Service实现
* @createDate 2025-09-17 11:37:06
*/
@Service
@Slf4j
public class PictureServiceImpl extends ServiceImpl<PictureMapper, Picture>
    implements PictureService{

    @Resource
    FileManager fileManager;
    @Resource
    private UserService userService;

    @Resource
    private SpaceService spaceService;

    @Resource
    private FilePictureUpload  filePictureUpload;

    @Resource
    private UrlPictureUpload  urlPictureUpload;

    @Resource
    private TransactionTemplate  transactionTemplate;

    @Resource
    private AliyunAiApi aliyunAiApi;

    @Resource
    private ExecutorService pictureThreadPool;
    @Autowired
    private ExecutorService pictureUploadExecutor;

    @Override
    public void validPicture(Picture picture) {
        ThrowUtils.throwIf(picture == null, ErrorCode.PARAMS_ERROR);
        // 从对象中取值
        Long id = picture.getId();
        String url = picture.getUrl();
        String introduction = picture.getIntroduction();
        // 修改数据时，id 不能为空，有参数则校验
        ThrowUtils.throwIf(ObjUtil.isNull(id), ErrorCode.PARAMS_ERROR, "id不能为空");
        // 如果传递了url，才校验
        if(StrUtil.isNotBlank(url)) {
            ThrowUtils.throwIf(url.length() > 1024, ErrorCode.PARAMS_ERROR, "url 过长");
        }
        // 如果传递了简介，才校验
        if(StrUtil.isNotBlank(introduction)) {
            ThrowUtils.throwIf(introduction.length() > 800, ErrorCode.PARAMS_ERROR, "简介过长");
        }
    }

    @Override
    public PictureVO uploadPicture(Object inputSource , PictureUploadRequest pictureUploadRequest, User loginUser) {

        // 校验参数
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);


        // 校验空间是否存在
        Long spaceId = pictureUploadRequest.getSpaceId();

        log.info("uploadPicture-传入spaceId = {}", spaceId);

        if(spaceId != null) {
            Space space = spaceService.getById(spaceId);
            ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");

            // 已经改为使用统一的权限校验
            // 检测是否有空间的权限，仅空间的管理员可以上传
//            if(!loginUser.getId().equals(space.getUserId())) {
//                log.error("uploadPicture-空间权限校验失败: loginUserId = {}, spaceOwnerId = {}",
//                        loginUser.getId(), space.getUserId());
//                throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "没有空间权限");
//            }

            // 校验额度
            if(space.getTotalCount() >= space.getMaxCount()) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "空间条数不足");
            }

            if(space.getTotalSize() >= space.getMaxSize()) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "空间大小不足");
            }
        }

        // 判断是新增还是删除
        Long pictureId = null;
        if(pictureUploadRequest.getId() != null){
            pictureId = pictureUploadRequest.getId();
        }
        // 如果是更新，判断图片是否存在
        if(pictureId != null){

            Picture oldPicture = this.getById(pictureId);
            ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");

            // ===== 日志 3：原图片空间信息 =====
            log.info("uploadPicture-更新模式: pictureId = {}, oldSpaceId = {}",
                    pictureId, oldPicture.getSpaceId());

            // 已经改为使用统一的权限校验
            // 仅本人或者管理员可以更新图片
//            if(!oldPicture.getUserId().equals(loginUser.getId()) && !userService.isAdmin(loginUser)){
//
//                throw new BusinessException(ErrorCode.NO_AUTH_ERROR,"无权限");
//
//            }

            // 校验空间是否一致
            // 如果没有传spaceId, 则复用原有的spaceId
            if(spaceId == null) {
                if(oldPicture.getSpaceId() != null) {
                    spaceId = oldPicture.getSpaceId();
                }
                else {
                    // 传了spaceId, 必须与原图片的空间id一致
                     if(ObjUtil.notEqual(spaceId, oldPicture.getSpaceId())) {
                         throw new BusinessException(ErrorCode.PARAMS_ERROR, "空间id不一致");
                     }
                }
            }

//            boolean exists = this.lambdaQuery()
//                    .eq(Picture::getId, pictureId)
//                    .exists();
//            ThrowUtils.throwIf(!exists, ErrorCode.NOT_FOUND_ERROR, "请求数据不存在");
        }
        // 上传图片，得到图片信息
        // 按照用户id 划分目录   => 改为按照空间划分目录
        String uploadPathPrefix;
        if(spaceId == null) {
            // 公共图库
            uploadPathPrefix = String.format("/public/%s", loginUser.getId());
        }
        else {
            // 空间
            uploadPathPrefix = String.format("/space/%s", spaceId);
        }

        //String uploadPathPrefix = String.format("/public/%s", loginUser.getId());

        // 根据 inputSource 的类型区分上传方式
        PictureUploadTemplate pictureUploadTemplate = filePictureUpload;
        if(inputSource instanceof String) {
            pictureUploadTemplate = urlPictureUpload;
        }

        UploadPictureResult uploadPictureResult = pictureUploadTemplate.uploadPicture(inputSource, uploadPathPrefix);

        // 构造要入库的图片信息
        Picture picture = new Picture();
        picture.setSpaceId(spaceId); // 指定空间id
        picture.setUrl(uploadPictureResult.getUrl());
        String picName = uploadPictureResult.getName();
        // 支持外层传递图片名称
        if(pictureUploadRequest != null && StrUtil.isNotBlank(pictureUploadRequest.getPicName())) {
            picName = pictureUploadRequest.getPicName();
        }

        picture.setName(picName);
        picture.setPicSize(uploadPictureResult.getPicSize());
        picture.setPicWidth(uploadPictureResult.getPicWidth());
        picture.setPicHeight(uploadPictureResult.getPicHeight());
        picture.setPicScale(uploadPictureResult.getPicScale());
        picture.setPicFormat(uploadPictureResult.getPicFormat());
        picture.setPicColor(uploadPictureResult.getPicColor());
        picture.setUserId(loginUser.getId());

        // 补充审核参数
        this.fillReviewParams(picture, loginUser);

        // 操作数据库
        // 如果pictureId 不为空，表示更新，否则是新增
        if(pictureId != null) {
            // 如果是更新，需要补充 id 和编辑时间
            picture.setId(pictureId);
            picture.setEditTime(new Date());
        }

        // 开启事务
        Long finalSpaceId = spaceId;
        transactionTemplate.execute(status -> {
            // 插入数据
            boolean result = this.saveOrUpdate(picture);
            ThrowUtils.throwIf(!result, ErrorCode.PARAMS_ERROR, "图片上传失败, 数据库操作失败");
            if(finalSpaceId != null) {
                // 更新空间的使用额度
                boolean update = spaceService.lambdaUpdate()
                        .eq(Space::getId, finalSpaceId)
                        .setSql("totalSize = totalSize + " + picture.getPicSize())
                        .setSql("totalCount = totalCount + 1")
                        .update();
                ThrowUtils.throwIf(!update, ErrorCode.SYSTEM_ERROR, "额度更新失败");
            }
            return picture;
        });

        return PictureVO.objToVo(picture);
    }


    @Override
    public PictureVO uploadPictureNewVersion(Object inputSource, PictureUploadRequest pictureUploadRequest, User loginUser) {

        // 1. 登录校验
        validateLoginUser(loginUser);

        // 2. 获取空间 （包含空间权限，额度校验）
        Space space = checkAndGetSpace(pictureUploadRequest, loginUser);

        // 3. 获取旧图片（更新时）
        Picture oldPicture = checkAndGetOldPicture(pictureUploadRequest, loginUser);

        // 4. 修正 spaceId（更新图片时保持空间一致）
        Long spaceId = determineSpaceId(pictureUploadRequest.getSpaceId(), oldPicture);

        // 5. 构造上传路径
        String uploadPath = buildUploadPath(spaceId, loginUser);

        // 6. 上传图片
        UploadPictureResult uploadResult = uploadPictureToCos(inputSource, uploadPath);

        // 7. 构造 Picture
        Picture picture = buildPictureEntity(
                uploadResult,
                pictureUploadRequest,
                loginUser,
                spaceId,
                oldPicture
        );

        // 8. 保存数据库
        savePictureWithTransaction(picture, oldPicture, spaceId);

        return PictureVO.objToVo(picture);

    }


    @Override
    public PictureVO getPictureVO(Picture picture, HttpServletRequest request) {
        // 对象转封装类
        PictureVO pictureVO = PictureVO.objToVo(picture);
        // 关联查询用户信息
        Long userId = picture.getUserId();
        if(userId != null && userId > 0) {
            User user = userService.getById(userId);
            UserVO userVO = userService.getUserVO(user);
            pictureVO.setUser(userVO);
        }
        return pictureVO;
    }

    @Override
    public Page<PictureVO> getPictureVOPage(Page<Picture> picturePage, HttpServletRequest request) {

        List<Picture> pictureList = picturePage.getRecords();
        Page<PictureVO> pictureVOPage = new Page<>(picturePage.getCurrent(), picturePage.getSize(), picturePage.getTotal());
        if(CollUtil.isEmpty(pictureList)) {
            return pictureVOPage;
        }

        // 对象列表 -》封装对象列表
        List<PictureVO> pictureVOList = pictureList.stream()
                .map(PictureVO::objToVo)
                .collect(Collectors.toList());

        // 1. 关联查询用户信息
        // 1，2，3，4
        Set<Long> userIdSet = pictureList.stream().map(Picture::getUserId).collect(Collectors.toSet());
        // 1 => user1, 2 => user2
        Map<Long, List<User>> userIdUserListMap = userService.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        // 2. 填充信息
        pictureVOList.forEach(pictureVO -> {
                    Long userId = pictureVO.getUserId();
                    User user = null;
                    if(userIdUserListMap.containsKey(userId)) {
                        user = userIdUserListMap.get(userId).get(0);
                    }
                    pictureVO.setUser(userService.getUserVO(user));
        });
        pictureVOPage.setRecords(pictureVOList);
        return pictureVOPage;
    }

    @Override
    public QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest pictureQueryRequest) {

        QueryWrapper<Picture> queryWrapper = new QueryWrapper<>();

        if(pictureQueryRequest == null) {
            return queryWrapper;
        }

        // 从对象中取值
        Long id = pictureQueryRequest.getId();
        String name = pictureQueryRequest.getName();
        String introduction = pictureQueryRequest.getIntroduction();
        List<String> tags = pictureQueryRequest.getTags();
        String category = pictureQueryRequest.getCategory();
        Integer picHeight = pictureQueryRequest.getPicHeight();
        Integer picWidth = pictureQueryRequest.getPicWidth();
        String picFormat = pictureQueryRequest.getPicFormat();
        Double picScale = pictureQueryRequest.getPicScale();
        String searchText = pictureQueryRequest.getSearchText();
        Long userId = pictureQueryRequest.getUserId();
        Long spaceId = pictureQueryRequest.getSpaceId();
        boolean nullSpaceId = pictureQueryRequest.isNullSpaceId();

        Date startEditTime = pictureQueryRequest.getStartEditTime();
        Date endEditTime = pictureQueryRequest.getEndEditTime();

        Long reviewerId = pictureQueryRequest.getReviewerId();
        String reviewMessage = pictureQueryRequest.getReviewMessage();
        Date reviewTime = pictureQueryRequest.getReviewTime();
        Integer reviewStatus = pictureQueryRequest.getReviewStatus();

        String sortField = pictureQueryRequest.getSortField();
        String sortOrder = pictureQueryRequest.getSortOrder();

        // 从多字段中搜索
        if(StrUtil.isNotBlank(searchText)) {
            // 需要拼接查询条件
            queryWrapper.and(qw -> qw.like("name", searchText)
                    .or()
                    .like("introduction", searchText)
            );
        }

        queryWrapper.eq(ObjUtil.isNotEmpty(id), "id", id);
        queryWrapper.like(StrUtil.isNotEmpty(name), "name", name);
        queryWrapper.like(StrUtil.isNotEmpty(introduction), "introduction", introduction);
        queryWrapper.eq(ObjUtil.isNotEmpty(picScale), "picScale", picScale);
        queryWrapper.eq(ObjUtil.isNotEmpty(picWidth), "picWidth", picWidth);
        queryWrapper.eq(ObjUtil.isNotEmpty(picHeight), "picHeight", picHeight);
        queryWrapper.like(ObjUtil.isNotEmpty(picFormat), "picFormat", picFormat);
        queryWrapper.eq(ObjUtil.isNotEmpty(userId), "userId", userId);
        queryWrapper.eq(ObjUtil.isNotEmpty(spaceId), "spaceId", spaceId);
        queryWrapper.isNull(nullSpaceId, "spaceId");
        queryWrapper.eq(ObjUtil.isNotEmpty(category), "category", category);

        queryWrapper.eq(ObjUtil.isNotEmpty(reviewStatus), "reviewStatus", reviewStatus);
        queryWrapper.eq(ObjUtil.isNotEmpty(reviewerId), "reviewerId", reviewerId);
        queryWrapper.like(StrUtil.isNotEmpty(reviewMessage), "reviewMessage", reviewMessage);

        queryWrapper.ge(ObjUtil.isNotEmpty(startEditTime), "editTime" , startEditTime);
        queryWrapper.lt(ObjUtil.isNotEmpty(endEditTime), "editTime" , endEditTime);



        // JSON 数组查询
        if(CollUtil.isNotEmpty(tags)) {

            for(String tag : tags) {
                queryWrapper.like("tags","\"" + tag + "\"");
            }
        }

        // 排序
        queryWrapper.orderBy(StrUtil.isNotBlank(sortField), sortOrder.equals("ascend"),  sortField);

        return queryWrapper;
    }

    @Override
    public void doPictureReview(PictureReviewRequest pictureReviewRequest, User loginUser) {

        // 1. 校验参数
        ThrowUtils.throwIf(pictureReviewRequest == null, ErrorCode.PARAMS_ERROR);
        Long id = pictureReviewRequest.getId();
        Integer reviewStatus = pictureReviewRequest.getReviewStatus();
        PictureReviewStatusEnum reviewStatusEnum = PictureReviewStatusEnum.getByValue(reviewStatus);
        String reviewMessage = pictureReviewRequest.getReviewMessage();
        if(id ==null || reviewStatusEnum == null || PictureReviewStatusEnum.REVIEWING.equals(reviewStatusEnum)) {
            throw new BusinessException( ErrorCode.PARAMS_ERROR);
        }
        // 2. 判断图片是否存在
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR);
        // 3. 校验审核状态是否重复
        if(oldPicture.getReviewStatus().equals(reviewStatusEnum)) {
            throw new BusinessException( ErrorCode.PARAMS_ERROR, "请勿重复审核");
        }
        // 4. 数据库操作
        Picture updatePicture = new Picture();
        BeanUtils.copyProperties(pictureReviewRequest, updatePicture);
        updatePicture.setReviewerId(loginUser.getId());
        updatePicture.setReviewTime(new Date());
        boolean result = this.updateById(updatePicture);
        ThrowUtils.throwIf(!result, ErrorCode.SYSTEM_ERROR);
    }


    /**
     * 填充审核参数
     * @param picture
     * @param loginUser
     */
    @Override
    public void fillReviewParams(Picture picture, User loginUser) {

        if(userService.isAdmin(loginUser)) {
            // 管理员自动过审
            picture.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            picture.setReviewerId(loginUser.getId());
            picture.setReviewTime(new Date());
            picture.setReviewMessage("管理员自动过审");
        }
        else {
            // 非管理员, 无论是编辑还是创建，都是待审核
            picture.setReviewStatus(PictureReviewStatusEnum.REVIEWING.getValue());

        }
    }

    @Override
    public Integer uploadPictureByBatch(PictureUploadByBatchRequest pictureUploadByBatchRequest, User loginUser) {

        // 校验参数
        String searchText = pictureUploadByBatchRequest.getSearchText();
        Integer count = pictureUploadByBatchRequest.getCount();
        String namePrefix = pictureUploadByBatchRequest.getNamePrefix();
        ThrowUtils.throwIf(count > 30, ErrorCode.PARAMS_ERROR, "抓取数量最多30条");

        // 名称前缀默认为搜索关键词
        if(StrUtil.isBlank(namePrefix)) {
            namePrefix = searchText;

        }

        // 抓取内容
        String fetchUrl = String.format("https://cn.bing.com/images/async?q=%s&mmasync=1", searchText);
        Document document;
        try {
            document = Jsoup.connect(fetchUrl).get();
        } catch (IOException e) {
            log.error("获取页面失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "获取页面失败");
        }


        // 解析内容
        Element div = document.getElementsByClass("dgControl").first();
        if(ObjUtil.isEmpty(div)) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "获取元素失败");
        }
        Elements imgElementList = div.select("img.mimg");
        // 遍历元素，依次处理上传图片
        int uploadCount = 0;
        for(Element imgElement : imgElementList) {
            String fileUrl = imgElement.attr("src");
            if(StrUtil.isBlank(fileUrl)) {
                log.info("当前链接为空，已跳过: {}", fileUrl);
                continue;
            }
            // 处理图片的地址，防止转义和对象存储冲突的问题
            // codeather.cn?yupi=dog, 应该只保留 codefather.cn
            int questionMarkIndex = fileUrl.indexOf("?");
            if(questionMarkIndex > -1) {
                fileUrl = fileUrl.substring(0, questionMarkIndex);
            }
            // 上传图片
            PictureUploadRequest pictureUploadRequest = new PictureUploadRequest();
            pictureUploadRequest.setFileUrl(fileUrl);
            pictureUploadRequest.setPicName(namePrefix + (uploadCount + 1));

            try {
                PictureVO pictureVO = this.uploadPicture(fileUrl, pictureUploadRequest, loginUser);
                log.info("图片上传成功， id = {}", pictureVO.getId());
                uploadCount++;
            } catch (Exception e) {
                log.error("图片上传失败", e);
                continue;
            }
            
            if(uploadCount >= count) {
                break;
            }
        }

        return uploadCount;
    }

    @Override
    public Integer uploadPictureByBatchConcurrent(PictureUploadByBatchRequest pictureUploadByBatchRequest, User loginUser) {

        // 校验参数
        String searchText = pictureUploadByBatchRequest.getSearchText();
        Integer count = pictureUploadByBatchRequest.getCount();
        String namePrefix = pictureUploadByBatchRequest.getNamePrefix();
        ThrowUtils.throwIf(count > 30, ErrorCode.PARAMS_ERROR, "抓取数量最多30条");

        // 名称前缀默认为搜索关键词
        if(StrUtil.isBlank(namePrefix)) {
            namePrefix = searchText;

        }

        // 抓取内容
        String fetchUrl = String.format("https://cn.bing.com/images/async?q=%s&mmasync=1", searchText);
        Document document;
        try {
            document = Jsoup.connect(fetchUrl).get();
        } catch (IOException e) {
            log.error("获取页面失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "获取页面失败");
        }


        // 解析内容
        Element div = document.getElementsByClass("dgControl").first();
        if(ObjUtil.isEmpty(div)) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "获取元素失败");
        }
        Elements imgElementList = div.select("img.mimg");

        List<CompletableFuture<Boolean>> futureList = new ArrayList<>();

        int taskIndex = 0;

        for(Element imgElement : imgElementList) {

            if(taskIndex >= count) {
                break;
            }

            String fileUrl = imgElement.attr("src");
            if(StrUtil.isBlank(fileUrl)) {
                continue;
            }

            int questionMarkIndex = fileUrl.indexOf("?");
            if(questionMarkIndex > -1) {
                fileUrl = fileUrl.substring(0, questionMarkIndex);
            }

            final String finalFileUrl = fileUrl;
            final String picName = namePrefix + (taskIndex + 1);

            // 创建异步任务
            CompletableFuture<Boolean> future = CompletableFuture.supplyAsync(() -> {

                PictureUploadRequest pictureUploadRequest = new PictureUploadRequest();
                pictureUploadRequest.setFileUrl(finalFileUrl);
                pictureUploadRequest.setPicName(picName);

                try {
                    PictureVO pictureVO = this.uploadPicture(finalFileUrl, pictureUploadRequest, loginUser);

                    log.info("图片上传成功，id={}", pictureVO.getId());
                    return true;
                } catch (Exception e) {
                    log.error("图片上传失败，url={}", finalFileUrl, e);
                    return false;
                }


            }, pictureUploadExecutor);

            futureList.add(future);
            taskIndex++;
        }

        // 等所有 CompletableFuture 都执行完，再继续往下走。
        CompletableFuture.allOf(
                futureList.toArray(new CompletableFuture[0])
        ).join();

        long successCount = futureList.stream()
                .map(CompletableFuture::join)
                .filter(Boolean::booleanValue)
                .count();

        return (int) successCount;

    }


    @Override
    public void deletePicture(long pictureId, User loginUser) {
        ThrowUtils.throwIf(pictureId <= 0, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        //判断是否存在
        Picture oldPicture = this.getById(pictureId);
        ThrowUtils.throwIf(oldPicture == null || oldPicture.getId() <= 0, ErrorCode.NOT_FOUND_ERROR);

        // 校验权限，已经改为使用注解鉴权
        //checkPictureAuth(loginUser, oldPicture);

        // 开启事务
        transactionTemplate.execute( status ->{
            // 操作数据库
            boolean result = this.removeById(pictureId);
            ThrowUtils.throwIf(!result, ErrorCode.SYSTEM_ERROR);
            // 更新空间的使用额度, 释放额度
            boolean update = spaceService.lambdaUpdate()
                    .eq(Space::getId, oldPicture.getSpaceId())
                    .setSql("totalSize = totalSize - " + oldPicture.getPicSize())
                    .setSql("totalCount = totalCount - 1")
                    .update();
            ThrowUtils.throwIf(!update, ErrorCode.SYSTEM_ERROR, "额度更新失败");
            return oldPicture;
        });
    }

    @Override
    public void editPicture(PictureEditRequest pictureEditRequest, User loginUser) {
        // 此处将实体类和dto进行转换
        Picture picture = new Picture();
        BeanUtils.copyProperties(pictureEditRequest, picture);
        // 注意将list 转化为 string
        picture.setTags(JSONUtil.toJsonStr(pictureEditRequest.getTags()));
        // 设置编辑时间
        picture.setEditTime(new Date());
        // 数据校验
        this.validPicture(picture);

        // 判断是否存在
        long id = pictureEditRequest.getId();
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR);

        // 校验权限，已经改为使用注解鉴权
        //checkPictureAuth(loginUser, oldPicture);

        // 补充审核参数
        this.fillReviewParams(picture, loginUser);

        // 操作数据库
        boolean result = this.updateById(picture);
        ThrowUtils.throwIf(!result, ErrorCode.SYSTEM_ERROR);
    }

    @Override
    public void checkPictureAuth(User loginUser, Picture picture) {
        Long spaceId = picture.getSpaceId();
        Long loginUserId = loginUser.getId();
        if(spaceId == null) {
             // 公共图库，仅管理员和本人可操作
            if(!picture.getUserId().equals(loginUserId) && !userService.isAdmin(loginUser)) {
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
            }
            else {
                // 私有空间，仅空间管理员可操作
                if(!picture.getUserId().equals(loginUserId)) {
                    throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
                }
            }
        }
    }

    /**
     * 根据颜色搜索图片
     * @param spaceId
     * @param picColor
     * @param loginUser
     * @return
     */
    @Override
    public List<PictureVO> searchPictureByColor(Long spaceId, String picColor, User loginUser) {

        // 1.校验参数
        ThrowUtils.throwIf(spaceId == null || StrUtil.isBlank(picColor), ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        // 2.校验空间权限
        Space space = spaceService.getById(spaceId);
        ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
        if( !space.getUserId().equals(loginUser.getId()) ) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "无权限访问");
        }
        // 3.查询该空间下的所有图片（必须要有主色调）
        List<Picture> pictureList = this.lambdaQuery()
                .eq(Picture::getSpaceId, spaceId)
                .isNotNull(Picture::getPicColor)
                .list();
        // 如果该空间里没有图片，直接返回空列表
        if(CollUtil.isEmpty(pictureList)) {
            return new ArrayList<>();
        }

        // 将颜色字符串转化为主色调
        Color targetColor = Color.decode(picColor);
        // 4. 计算相似度并排序
        List<Picture> sortedPictureList = pictureList.stream()
                .sorted(Comparator.comparingDouble(picture -> {
                    String hexColor = picture.getPicColor();
                    // 没有主色调的图片会默认排序到最后
                    if(StrUtil.isBlank(hexColor)) {
                        return Double.MAX_VALUE;
                    }
                    Color pictureColor = Color.decode(hexColor);
                    // 计算相似度
                    // 值越大越相似
                    return -ColorSimilarUtils.calculateSimilarity(targetColor, pictureColor);
                }))
                .limit(12) // 取前 12 个
                .collect(Collectors.toList());
        // 5. 返回结果
        return sortedPictureList.stream()
                .map(PictureVO::objToVo)
                .collect(Collectors.toList());
    }

    @Override
    public void editPictureByBatch(PictureEditByBatchRequest pictureEditByBatchRequest, User loginUser) {
        // 1. 获取和校验参数
        List<Long> pictureIdList = pictureEditByBatchRequest.getPictureIdList();
        String spaceId = pictureEditByBatchRequest.getSpaceId();
        List<String> tags = pictureEditByBatchRequest.getTags();
        String category = pictureEditByBatchRequest.getCategory();

        ThrowUtils.throwIf(CollUtil.isEmpty(pictureIdList), ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(spaceId == null, ErrorCode.PARAMS_ERROR);

        // 2. 校验空间权限
        Space space = spaceService.getById(spaceId);
        ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
        if( !space.getUserId().equals(loginUser.getId()) ) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "没有空间访问权限");
        }

        // 3. 查询指定图片 （仅选择需要的字段）
        List<Picture> pictureList = this.lambdaQuery()
                .select(Picture::getId, Picture::getSpaceId)
                .eq(Picture::getSpaceId, spaceId)
                .in(Picture::getId, pictureIdList)
                .list();

        if(CollUtil.isEmpty(pictureList)) {
            return;
        }

        // 4. 更新分类和标签
        pictureList.forEach(picture -> {
            if(StrUtil.isNotBlank(category)) {
                picture.setCategory(category);
            }
            if(CollUtil.isNotEmpty(tags)) {
                picture.setTags(JSONUtil.toJsonStr(tags));
            }
        });

        // 批量重命名
        String nameRule = pictureEditByBatchRequest.getNameRule();
        fillPictureWithNameRule(pictureList, nameRule);

        // 5. 操作数据库进行批量更新
        boolean result = this.updateBatchById(pictureList);

        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR,"批量编辑失败");

    }

    @Override
    public CreateOutPaintingTaskResponse createPictureOutPaintingTask(CreatePictureOutPaintingTaskRequest createPictureOutPaintingTaskRequest, User loginUser) {
        // 获取图片信息
        Long pictureId = createPictureOutPaintingTaskRequest.getPictureId();
        Picture picture = this.getById(pictureId);
        ThrowUtils.throwIf(picture == null, ErrorCode.PARAMS_ERROR,"图片不存在");
        // 校验权限，已经改为使用注解鉴权
        //checkPictureAuth(loginUser, picture);
        // 创建扩图任务
        CreateOutPaintingTaskRequest createOutPaintingTaskRequest = new CreateOutPaintingTaskRequest();
        CreateOutPaintingTaskRequest.Input input = new CreateOutPaintingTaskRequest.Input();
        input.setImageUrl(picture.getUrl());
        createOutPaintingTaskRequest.setInput(input);
        // 设置扩图参数
        createOutPaintingTaskRequest.setParameters(createPictureOutPaintingTaskRequest.getParameters());

        log.info("扩图请求参数: {}", JSONUtil.toJsonStr(createOutPaintingTaskRequest));

        // 创建任务
        return aliyunAiApi.createOutPaintingTask(createOutPaintingTaskRequest);
    }

    /**
     * nameRule 格式：图片{序号}
     * @param pictureList
     * @param nameRule
     */
    private void fillPictureWithNameRule(List<Picture> pictureList, String nameRule) {

        if(CollUtil.isEmpty(pictureList) || StrUtil.isBlank(nameRule)) {
            return;
        }
        long count = 1;

        try {
            for(Picture picture : pictureList) {
                String pictureName = nameRule.replaceAll("\\{序号}", String.valueOf(count++));
                picture.setName(pictureName);
            }

        } catch (Exception e) {
            log.error("名称解析错误", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "名称解析错误");
        }


    }


    /**
     * 登录校验
     * @param loginUser
     */
    private void validateLoginUser(User loginUser) {
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
    }

    /**
     * 空间校验
     * @param pictureUploadRequest
     * @param loginUser
     * @return
     */
    private Space checkAndGetSpace(PictureUploadRequest pictureUploadRequest, User loginUser) {

        // 获取空间参数
        Long spaceId = pictureUploadRequest.getSpaceId();

        // 如果是公共图库里的图片，则没有限制要求
        if(spaceId == null) {
            return null;
        }

        // 如果是私人空间或者团队空间，需要进行配额校验
        Space space = spaceService.getById(spaceId);
        ThrowUtils.throwIf(space == null, ErrorCode.PARAMS_ERROR, "空间不存在");

        // 配额校验
        if (space.getTotalCount() >= space.getMaxCount()) {
            throw new BusinessException(
                    ErrorCode.SYSTEM_ERROR,
                    "空间条数不足");
        }

        if (space.getTotalSize() >= space.getMaxSize()) {
            throw new BusinessException(
                    ErrorCode.SYSTEM_ERROR,
                    "空间大小不足");
        }

        return space;
    }

    /**
     * 获取旧图片
     * @param pictureUploadRequest
     * @param loginUser
     * @return
     */
    private Picture checkAndGetOldPicture(PictureUploadRequest pictureUploadRequest, User loginUser) {

        // 获取上传图片id
        Long pictureId = pictureUploadRequest.getId();

        // 如果图片id为 null，表示为新增图片
        if(pictureId == null) {
            return null;
        }

        // 如果图片id不为 null，表示更新数据库里已经存在的图片
        Picture oldPicture = this.getById(pictureId);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");

        return oldPicture;
    }

    /**
     * 处理 SpaceId
     * @param requestSpaceId
     * @param oldPicture
     * @return
     */
    private Long determineSpaceId(Long requestSpaceId, Picture oldPicture) {

        // 表示为新增图片
        if(oldPicture == null) {
            return requestSpaceId;
        }

        // 更新图片，而且是公共图库的图片，返回老图的 spaceId
        if(requestSpaceId == null) {
            return oldPicture.getSpaceId();
        }

        if(ObjUtil.notEqual(requestSpaceId, oldPicture.getSpaceId())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR,"空间 id 不一致");
        }

        // 更新图片，而且是私人空间或团队空间的图片，返回老图的 spaceId
        return requestSpaceId;
    }


    /**
     * 上传路径
     * @param spaceId
     * @param loginUser
     * @return
     */
    private String buildUploadPath(Long spaceId, User loginUser) {

        if (spaceId == null) {
            return String.format(
                    "/public/%s",
                    loginUser.getId());
        }

        return String.format("/space/%s", spaceId);
    }

    /**
     * 上传 COS
     * @param inputSource
     * @param uploadPath
     * @return
     */
    private UploadPictureResult uploadPictureToCos(Object inputSource, String uploadPath) {

        PictureUploadTemplate template = filePictureUpload;

        if (inputSource instanceof String) {
            template = urlPictureUpload;
        }

        return template.uploadPicture(inputSource, uploadPath);
    }

    /**
     * 构造 Picture
     * @param result
     * @param request
     * @param loginUser
     * @param spaceId
     * @param oldPicture
     * @return
     */
    private Picture buildPictureEntity(UploadPictureResult result, PictureUploadRequest request,
            User loginUser,
            Long spaceId,
            Picture oldPicture) {

        Picture picture = new Picture();
        picture.setSpaceId(spaceId);
        picture.setUrl(result.getUrl());

        String picName = result.getName();

        if (StrUtil.isNotBlank(request.getPicName())) {
            picName = request.getPicName();
        }

        picture.setName(picName);
        picture.setPicSize(result.getPicSize());
        picture.setPicWidth(result.getPicWidth());
        picture.setPicHeight(result.getPicHeight());
        picture.setPicScale(result.getPicScale());
        picture.setPicFormat(result.getPicFormat());
        picture.setPicColor(result.getPicColor());
        picture.setUserId(loginUser.getId());
        fillReviewParams(picture, loginUser);

        if (oldPicture != null) {

            picture.setId(oldPicture.getId());

            picture.setEditTime(new Date());
        }

        return picture;
    }

    /**
     * 更新数据库，开启事务
     * @param picture
     * @param oldPicture
     * @param spaceId
     */
    private void savePictureWithTransaction(Picture picture, Picture oldPicture, Long spaceId) {

        transactionTemplate.execute(status -> {

            boolean result;

            if (oldPicture == null) {
                result = save(picture);
            } else {
                result = updateById(picture);
            }

            ThrowUtils.throwIf(!result, ErrorCode.SYSTEM_ERROR, "保存图片失败");

            if (spaceId != null) {
                boolean update =
                        spaceService.lambdaUpdate()
                                .eq(Space::getId, spaceId)
                                .setSql("totalSize = totalSize + " + picture.getPicSize())
                                .setSql("totalCount = totalCount + 1")
                                .update();

                ThrowUtils.throwIf(!update, ErrorCode.SYSTEM_ERROR, "额度更新失败");
            }

            return null;
        });
    }

}





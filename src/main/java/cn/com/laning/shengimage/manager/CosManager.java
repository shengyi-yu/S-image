package cn.com.laning.shengimage.manager;


import cn.com.laning.shengimage.config.CosClientConfig;
import cn.hutool.core.io.FileUtil;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.model.COSObject;
import com.qcloud.cos.model.GetObjectRequest;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.model.PutObjectResult;
import com.qcloud.cos.model.ciModel.persistence.PicOperations;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.File;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Component
public class CosManager {

    @Resource
    private CosClientConfig cosClientConfig;

    @Resource
    private COSClient cosClient;

    /**
     * 上传对象
     *
     * @param key  唯一键
     * @param file 文件
     */
    public PutObjectResult putObject(String key, File file) {
        PutObjectRequest putObjectRequest = new PutObjectRequest(cosClientConfig.getBucket(), key,
                file);
        return cosClient.putObject(putObjectRequest);
    }

    public COSObject getObject(String key) {
        GetObjectRequest getObjectRequest = new GetObjectRequest(cosClientConfig.getBucket(), key);
        return cosClient.getObject(cosClientConfig.getBucket(), key);
    }

    /**
     * 上传对象
     *
     * @param key  唯一键
     * @param file 文件
     */
    public PutObjectResult putPictureObject(String key, File file) {
        PutObjectRequest putObjectRequest = new PutObjectRequest(cosClientConfig.getBucket(), key,
                file);
        // 对图片进行处理（获取基本信息也被视作为一种处理）
        PicOperations picOperations = new PicOperations();
        // 1 表示返回原图信息
        picOperations.setIsPicInfo(1);
        List<PicOperations.Rule> rules = new ArrayList<>();
        // 图片压缩（转成 webp 格式 + 质量控制）
        String webpKey = FileUtil.mainName(key) + ".webp";
        PicOperations.Rule compressRule = new PicOperations.Rule();
        compressRule.setRule("imageMogr2/format/webp/quality/80");
        compressRule.setBucket(cosClientConfig.getBucket());
        compressRule.setFileId(webpKey);
        rules.add(compressRule);
        // 缩略图处理 仅对大于20kb的图片进行处理
        if(file.length() > 20 * 1024){
            PicOperations.Rule thumbnailRule = new PicOperations.Rule();
            thumbnailRule.setBucket(cosClientConfig.getBucket());
            // 缩略图也转 webp，体积更小
            String thumbnailKey = FileUtil.mainName(key) + "_thumbnail.webp";
            thumbnailRule.setFileId(thumbnailKey);
            // 尺寸 500x500，质量 75，转 webp
            thumbnailRule.setRule("imageMogr2/thumbnail/500x500>/quality/75/format/webp");
            rules.add(thumbnailRule);
        }
        // 构造处理参数
        picOperations.setRules(rules);
        putObjectRequest.setPicOperations(picOperations);
        return cosClient.putObject(putObjectRequest);
    }

    /**
     * 删除对象
     * @param key 唯一键
     */
    public void DeleteObject(String key) {
        cosClient.deleteObject(cosClientConfig.getBucket(), key);
    }

    /**
     * 按图片完整 URL 删除 COS 对象。
     *
     * 数据库存的是公网 URL，而 COS SDK 需要对象 key，不能把 URL 原样传进去。
     * 这里只接受当前桶域名或腾讯云 COS 域名，避免误删外部站点资源。
     *
     * @return true 表示已识别为 COS URL 并发起删除
     */
    public boolean deleteObjectByUrl(String fileUrl) {
        if (fileUrl == null || fileUrl.trim().isEmpty()) {
            return false;
        }
        try {
            URI fileUri = URI.create(fileUrl.trim());
            URI hostUri = URI.create(cosClientConfig.getHost());
            String fileHost = fileUri.getHost();
            String configuredHost = hostUri.getHost();
            if (fileHost == null || configuredHost == null) {
                return false;
            }
            boolean sameBucket = configuredHost.equalsIgnoreCase(fileHost)
                    || fileHost.toLowerCase().endsWith(".myqcloud.com");
            if (!sameBucket) {
                return false;
            }
            String key = URLDecoder.decode(fileUri.getPath(), StandardCharsets.UTF_8.name());
            key = key.replaceFirst("^/+", "");
            if (key.isEmpty()) {
                return false;
            }
            cosClient.deleteObject(cosClientConfig.getBucket(), key);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

}

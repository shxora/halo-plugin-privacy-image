/*
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
package dev.shxora.halo.privacyimage.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import run.halo.app.extension.AbstractExtension;
import run.halo.app.extension.GVK;

/**
 * 隐私图片记录。
 *
 * <p>原图与模糊图都存放在插件专属数据目录，模型只保存相对文件名。
 * 原图文件名不会出现在文章 HTML 或任何公开 API 中。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@GVK(group = "privacyimage.halo.run",
    version = "v1alpha1",
    kind = "PrivacyImage",
    plural = "privacyimages",
    singular = "privacyimage")
public class PrivacyImage extends AbstractExtension {

    private PrivacyImageSpec spec;

    @Data
    @Schema(name = "PrivacyImageSpec")
    public static class PrivacyImageSpec {
        @Schema(description = "上传者用户名")
        private String owner;

        @Schema(description = "原始文件名")
        private String originalFilename;

        @Schema(description = "原始文件 Content-Type")
        private String contentType;

        @Schema(description = "原图相对文件名")
        private String originalFile;

        @Schema(description = "模糊图相对文件名")
        private String blurredFile;

        @Schema(description = "模糊方式：gaussian / mosaic")
        private String blurType;

        @Schema(description = "模糊强度 1-100")
        private Integer strength;

        @Schema(description = "展示宽度")
        private Integer width;

        @Schema(description = "展示高度")
        private Integer height;

        @Schema(description = "创建时间")
        private Instant createdAt;
    }
}

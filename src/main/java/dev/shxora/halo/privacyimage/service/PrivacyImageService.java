/*
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
package dev.shxora.halo.privacyimage.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.plugin.PluginsRootGetter;
import dev.shxora.halo.privacyimage.model.PrivacyImage;

@Slf4j
@Service
public class PrivacyImageService {

    private final ReactiveExtensionClient client;
    private final Path dataDir;

    public PrivacyImageService(ReactiveExtensionClient client, PluginsRootGetter pluginsRootGetter) {
        this.client = client;
        this.dataDir = pluginsRootGetter.get().resolve("privacy-image").resolve("data");
        try {
            Files.createDirectories(dataDir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建隐私图片数据目录", e);
        }
    }

    public Mono<PrivacyImage> create(byte[] original, String filename,
        String blurType, int strength, String owner) {
        return Mono.fromCallable(() -> {
            String actualContentType = PrivacyImageProcessor.detectImageContentType(original);
            if (actualContentType == null) {
                throw new IllegalArgumentException("不支持的图片格式");
            }
            String id = UUID.randomUUID().toString();
            String originalFile = id + ".bin";
            String blurredFile = id + ".jpg";
            PrivacyImageProcessor.Processed processed =
                PrivacyImageProcessor.process(original, blurType, strength);
            writeAtomic(dataDir.resolve(originalFile), original);
            writeAtomic(dataDir.resolve(blurredFile), processed.bytes());

            PrivacyImage image = new PrivacyImage();
            image.setMetadata(new Metadata());
            image.getMetadata().setName(id);
            PrivacyImage.PrivacyImageSpec spec = new PrivacyImage.PrivacyImageSpec();
            spec.setOwner(owner);
            spec.setOriginalFilename(filename);
            spec.setContentType(actualContentType);
            spec.setOriginalFile(originalFile);
            spec.setBlurredFile(blurredFile);
            spec.setBlurType("mosaic".equalsIgnoreCase(blurType) ? "mosaic" : "gaussian");
            spec.setStrength(Math.max(20, Math.min(100, strength)));
            spec.setWidth(processed.width());
            spec.setHeight(processed.height());
            spec.setCreatedAt(Instant.now());
            image.setSpec(spec);
            return image;
        }).subscribeOn(Schedulers.boundedElastic())
            .flatMap(client::create)
            .doOnError(error -> log.error("创建隐私图片失败", error));
    }

    public Mono<PrivacyImage> get(String id) {
        return client.get(PrivacyImage.class, id);
    }

    public Mono<PrivacyImage> reprocess(PrivacyImage image, String blurType, int strength) {
        return Mono.fromCallable(() -> {
            byte[] original = Files.readAllBytes(dataDir.resolve(image.getSpec().getOriginalFile()));
            PrivacyImageProcessor.Processed processed =
                PrivacyImageProcessor.process(original, blurType, strength);
            writeAtomic(dataDir.resolve(image.getSpec().getBlurredFile()), processed.bytes());
            image.getSpec().setBlurType(
                "mosaic".equalsIgnoreCase(blurType) ? "mosaic" : "gaussian");
            image.getSpec().setStrength(Math.max(20, Math.min(100, strength)));
            image.getSpec().setWidth(processed.width());
            image.getSpec().setHeight(processed.height());
            return image;
        }).subscribeOn(Schedulers.boundedElastic())
            .flatMap(client::update);
    }

    public Mono<byte[]> readOriginal(PrivacyImage image) {
        return readFile(image.getSpec().getOriginalFile());
    }

    public Mono<byte[]> readBlurred(PrivacyImage image) {
        return readFile(image.getSpec().getBlurredFile());
    }

    public Mono<Void> deleteFiles(PrivacyImage image) {
        return Mono.fromRunnable(() -> {
            try {
                Files.deleteIfExists(dataDir.resolve(image.getSpec().getOriginalFile()));
                Files.deleteIfExists(dataDir.resolve(image.getSpec().getBlurredFile()));
            } catch (IOException e) {
                log.warn("删除隐私图片文件失败: {}", image.getMetadata().getName(), e);
            }
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    private Mono<byte[]> readFile(String filename) {
        return Mono.fromCallable(() -> Files.readAllBytes(dataDir.resolve(filename)))
            .subscribeOn(Schedulers.boundedElastic());
    }

    private static void writeAtomic(Path target, byte[] bytes) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), "privacy-", ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }
}


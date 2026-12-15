/*
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
package dev.shxora.halo.privacyimage;

import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.http.codec.multipart.FormFieldPart;
import org.springframework.http.codec.multipart.Part;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.app.extension.ReactiveExtensionClient;
import dev.shxora.halo.privacyimage.model.PrivacyImage;
import dev.shxora.halo.privacyimage.service.PrivacyImageProcessor;
import dev.shxora.halo.privacyimage.service.PrivacyImageService;

@Slf4j
@Component
@RequiredArgsConstructor
public class PrivacyImageEndpoint implements CustomEndpoint {

    private static final long MAX_UPLOAD_BYTES = 25L * 1024 * 1024;

    private final PrivacyImageService imageService;
    private final ReactiveExtensionClient client;

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .POST("/privacy-images", this::upload)
            .POST("/privacy-images/{id}/reprocess", this::reprocess)
            .GET("/privacy-images/{id}/view", this::view)
            .GET("/privacy-images/{id}/original", this::original)
            .DELETE("/privacy-images/{id}", this::delete)
            .build();
    }

    private Mono<ServerResponse> upload(ServerRequest request) {
        return currentUser()
            .flatMap(auth -> request.multipartData()
                .flatMap(parts -> {
                    FilePart filePart = filePart(parts);
                    if (filePart == null) {
                        return badRequest("缺少 file 字段");
                    }
                    Long contentLength = filePart.headers().getContentLength();
                    if (contentLength != null && contentLength > MAX_UPLOAD_BYTES) {
                        return badRequest("图片不能超过 25MB");
                    }
                    String blurType = field(parts, "blurType", "gaussian");
                    int strength = parseInt(field(parts, "strength", "60"), 60);
                    String filename = Optional.ofNullable(filePart.filename()).orElse("image");
                    return DataBufferUtils.join(filePart.content())
                        .flatMap(buffer -> {
                            try {
                                int size = buffer.readableByteCount();
                                if (size <= 0 || size > MAX_UPLOAD_BYTES) {
                                    return badRequest("图片大小不合法");
                                }
                                byte[] bytes = new byte[size];
                                buffer.read(bytes);
                                String actualContentType =
                                    PrivacyImageProcessor.detectImageContentType(bytes);
                                if (actualContentType == null) {
                                    return badRequest("不支持的图片格式");
                                }
                                return imageService.create(bytes, filename,
                                        blurType, strength, auth.getName())
                                    .flatMap(image -> ServerResponse.ok().bodyValue(toDto(image)));
                            } finally {
                                DataBufferUtils.release(buffer);
                            }
                        });
                }))
            .switchIfEmpty(unauthorized())
            .onErrorResume(error -> {
                log.error("上传隐私图片失败", error);
                return ServerResponse.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .bodyValue(Map.of("error", "生成隐私图片失败"));
            });
    }

    private Mono<ServerResponse> view(ServerRequest request) {
        String id = request.pathVariable("id");
        boolean preview = request.queryParam("preview")
            .map(value -> "1".equals(value) || "true".equalsIgnoreCase(value))
            .orElse(false);
        return imageService.get(id)
            .flatMap(image -> canViewOriginal(image)
                .flatMap(original -> {
                    boolean showOriginal = original && !preview;
                    Mono<byte[]> bytes = showOriginal
                        ? imageService.readOriginal(image)
                        : imageService.readBlurred(image);
                    return bytes.flatMap(data -> {
                        MediaType mediaType = showOriginal
                            ? safeImageMediaType(data)
                            : MediaType.IMAGE_JPEG;
                        ServerResponse.BodyBuilder response = ServerResponse.ok()
                            .contentType(mediaType)
                            .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                            .header(HttpHeaders.VARY, "Cookie")
                            .header("X-Content-Type-Options", "nosniff");
                        if (showOriginal
                            && MediaType.APPLICATION_OCTET_STREAM.equals(mediaType)) {
                            response.header(HttpHeaders.CONTENT_DISPOSITION,
                                "attachment; filename=\"original.bin\"");
                        }
                        return response.bodyValue(data);
                    });
                }))
            .switchIfEmpty(notFound());
    }

    private Mono<ServerResponse> original(ServerRequest request) {
        String id = request.pathVariable("id");
        return imageService.get(id)
            .flatMap(image -> canViewOriginal(image)
                .flatMap(allowed -> {
                    if (!allowed) {
                        return notFound();
                    }
                    return imageService.readOriginal(image)
                        .flatMap(data -> {
                            MediaType mediaType = safeImageMediaType(data);
                            ServerResponse.BodyBuilder response = ServerResponse.ok()
                                .contentType(mediaType)
                                .header(HttpHeaders.CACHE_CONTROL,
                                    "private, no-store, max-age=0")
                                .header(HttpHeaders.VARY, "Cookie")
                                .header("X-Content-Type-Options", "nosniff");
                            if (MediaType.APPLICATION_OCTET_STREAM.equals(mediaType)) {
                                response.header(HttpHeaders.CONTENT_DISPOSITION,
                                    "attachment; filename=\"original.bin\"");
                            }
                            return response.bodyValue(data);
                        });
                }))
            .switchIfEmpty(notFound());
    }

    private Mono<ServerResponse> reprocess(ServerRequest request) {
        String id = request.pathVariable("id");
        return currentUser()
            .flatMap(auth -> imageService.get(id)
                .flatMap(image -> {
                    if (!isOwnerOrAdmin(auth, image)) {
                        return forbidden();
                    }
                    return request.bodyToMono(Map.class)
                        .defaultIfEmpty(Map.of())
                        .flatMap(body -> {
                            String blurType = String.valueOf(
                                body.getOrDefault("blurType", image.getSpec().getBlurType()));
                            int strength = parseInt(
                                String.valueOf(body.getOrDefault("strength",
                                    image.getSpec().getStrength())), 60);
                            return imageService.reprocess(image, blurType, strength)
                                .flatMap(updated -> ServerResponse.ok().bodyValue(toDto(updated)));
                        });
                }))
            .switchIfEmpty(unauthorized())
            .onErrorResume(error -> {
                log.error("重新生成隐私图片失败", error);
                return ServerResponse.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .bodyValue(Map.of("error", "重新生成失败"));
            });
    }

    private Mono<ServerResponse> delete(ServerRequest request) {
        String id = request.pathVariable("id");
        return currentUser()
            .flatMap(auth -> imageService.get(id)
                .flatMap(image -> {
                    if (!isOwnerOrAdmin(auth, image)) {
                        return forbidden();
                    }
                    return imageService.deleteFiles(image)
                        .then(client.delete(image))
                        .then(ServerResponse.noContent().build());
                }))
            .switchIfEmpty(unauthorized());
    }

    private Mono<Authentication> currentUser() {
        return ReactiveSecurityContextHolder.getContext()
            .map(context -> context.getAuthentication())
            .filter(auth -> auth != null
                && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken));
    }

    private Mono<Boolean> canViewOriginal(PrivacyImage image) {
        return ReactiveSecurityContextHolder.getContext()
            .map(context -> context.getAuthentication())
            .map(auth -> isOwnerOrAdmin(auth, image))
            .defaultIfEmpty(false);
    }

    private boolean isOwnerOrAdmin(Authentication auth, PrivacyImage image) {
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return false;
        }
        return auth.getName().equals(image.getSpec().getOwner())
            || auth.getAuthorities().stream().anyMatch(authority -> {
                String name = authority.getAuthority();
                return "ROLE_super-role".equals(name)
                    || "super-role".equals(name)
                    || "ROLE_SUPER_ADMIN".equals(name)
                    || name.contains("super-admin");
            });
    }

    private static FilePart filePart(MultiValueMap<String, Part> parts) {
        Part part = parts.getFirst("file");
        return part instanceof FilePart filePart ? filePart : null;
    }

    private static String field(MultiValueMap<String, Part> parts, String name, String fallback) {
        Part part = parts.getFirst(name);
        if (part instanceof FormFieldPart fieldPart) {
            return fieldPart.value();
        }
        return fallback;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static MediaType safeImageMediaType(byte[] data) {
        String detected = PrivacyImageProcessor.detectImageContentType(data);
        if (detected == null) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(detected);
        } catch (Exception e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private static Map<String, Object> toDto(PrivacyImage image) {
        String id = image.getMetadata().getName();
        return Map.of(
            "id", id,
            "viewUrl", "/apis/api.privacyimage.halo.run/v1alpha1/privacy-images/" + id + "/view",
            "width", image.getSpec().getWidth(),
            "height", image.getSpec().getHeight(),
            "blurType", image.getSpec().getBlurType(),
            "strength", image.getSpec().getStrength()
        );
    }

    private static Mono<ServerResponse> badRequest(String message) {
        return ServerResponse.badRequest().bodyValue(Map.of("error", message));
    }

    private static Mono<ServerResponse> unauthorized() {
        return ServerResponse.status(HttpStatus.UNAUTHORIZED)
            .bodyValue(Map.of("error", "请先登录"));
    }

    private static Mono<ServerResponse> forbidden() {
        return ServerResponse.status(HttpStatus.FORBIDDEN)
            .bodyValue(Map.of("error", "无权操作"));
    }

    private static Mono<ServerResponse> notFound() {
        return ServerResponse.status(HttpStatus.NOT_FOUND)
            .bodyValue(Map.of("error", "图片不存在"));
    }

    @Override
    public GroupVersion groupVersion() {
        return GroupVersion.parseAPIVersion("api.privacyimage.halo.run/v1alpha1");
    }
}

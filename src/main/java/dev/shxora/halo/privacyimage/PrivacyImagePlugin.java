/*
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
package dev.shxora.halo.privacyimage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.extension.Scheme;
import run.halo.app.extension.SchemeManager;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;
import dev.shxora.halo.privacyimage.model.PrivacyImage;

@Slf4j
@Component
public class PrivacyImagePlugin extends BasePlugin {

    private final SchemeManager schemeManager;

    public PrivacyImagePlugin(PluginContext pluginContext, SchemeManager schemeManager) {
        super(pluginContext);
        this.schemeManager = schemeManager;
    }

    @Override
    public void start() {
        schemeManager.register(PrivacyImage.class);
        log.info("隐私图片插件已启动");
    }

    @Override
    public void stop() {
        schemeManager.unregister(Scheme.buildFromType(PrivacyImage.class));
    }
}

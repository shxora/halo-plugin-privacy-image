/**
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
import {
  Node,
  ToolboxItem,
  VueNodeViewRenderer,
  type Editor,
  type ExtensionOptions,
  type Range,
} from "@halo-dev/richtext-editor";
import { markRaw } from "vue";
import RiLock2Line from "~icons/ri/lock-2-line";
import PrivacyImageView from "./PrivacyImageView.vue";

declare module "@halo-dev/richtext-editor" {
  interface Commands<ReturnType> {
    privacyImage: {
      insertPrivacyImage: () => ReturnType;
    };
  }
}

const VIEW_BASE = "/apis/api.privacyimage.halo.run/v1alpha1/privacy-images";

function parseDisplayWidth(image: HTMLImageElement): number {
  const width = Number(image.getAttribute("width"));
  if (Number.isFinite(width) && width > 0) {
    return width;
  }
  const style = image.getAttribute("style") || "";
  const match = style.match(/(?:^|;)\s*width:\s*(\d+)px/i);
  return match ? Number(match[1]) : 0;
}

function parseTextAlign(image: HTMLImageElement): string {
  const value = (image.getAttribute("data-privacy-align") || "").toLowerCase();
  if (["left", "center", "right", "justify"].includes(value)) {
    return value;
  }
  const style = image.getAttribute("style") || "";
  const textAlign = style.match(/(?:^|;)\s*text-align:\s*(left|center|right|justify)/i);
  if (textAlign) {
    return textAlign[1]?.toLowerCase() || "left";
  }
  if (/margin-left:\s*auto/i.test(style) && /margin-right:\s*auto/i.test(style)) {
    return "center";
  }
  if (/margin-left:\s*auto/i.test(style)) {
    return "right";
  }
  return "left";
}

export const PrivacyImageExtension = Node.create<ExtensionOptions>({
  name: "privacyImage",
  priority: 1000,

  group: "block",
  atom: true,
  draggable: false,
  selectable: true,

  addAttributes() {
    return {
      id: { default: "" },
      blurType: { default: "gaussian" },
      strength: { default: 60 },
      width: { default: 0 },
      height: { default: 0 },
      displayWidth: { default: 0 },
      textAlign: { default: "left" },
      alt: { default: "" },
      version: { default: 0 },
    };
  },

  onCreate() {
    const textAlign = this.editor.extensionManager.extensions.find(
      (extension) => extension.name === "textAlign",
    );
    const types = (textAlign?.options as { types?: string[] } | undefined)?.types;
    if (Array.isArray(types) && !types.includes(this.name)) {
      types.push(this.name);
    }
  },

  parseHTML() {
    return [
      {
        tag: "img[data-privacy-image-id]",
        priority: 1000,
        getAttrs: (element) => {
          const image = element as HTMLImageElement;
          const id = image.getAttribute("data-privacy-image-id") || "";
          if (!id) return false;
          return {
            id,
            blurType: image.getAttribute("data-blur-type") || "gaussian",
            strength: Number(image.getAttribute("data-strength")) || 60,
            displayWidth: parseDisplayWidth(image),
            textAlign: parseTextAlign(image),
            alt: image.getAttribute("alt") || "",
          };
        },
      },
      {
        tag: 'img[src*="/privacy-images/"]',
        priority: 900,
        getAttrs: (element) => {
          const image = element as HTMLImageElement;
          const match = image
            .getAttribute("src")
            ?.match(/\/privacy-images\/([^/]+)\/view/);
          if (!match) return false;
          return {
            id: match[1],
            blurType: image.getAttribute("data-blur-type") || "gaussian",
            strength: Number(image.getAttribute("data-strength")) || 60,
            displayWidth: parseDisplayWidth(image),
            textAlign: parseTextAlign(image),
            alt: image.getAttribute("alt") || "",
          };
        },
      },
    ];
  },

  renderHTML({ node }) {
    const id = String(node.attrs.id || "");
    if (!id) {
      return ["span", { "data-privacy-image-empty": "true" }];
    }
    const displayWidth = Number(node.attrs.displayWidth) || 0;
    const textAlign = String(node.attrs.textAlign || "left");
    const styles = ["display: block", "max-width: 100%", "height: auto"];
    if (displayWidth > 0) {
      styles.push(`width: ${displayWidth}px`);
    }
    if (textAlign === "center") {
      styles.push("margin-left: auto", "margin-right: auto");
    } else if (textAlign === "right") {
      styles.push("margin-left: auto", "margin-right: 0");
    } else {
      styles.push("margin-left: 0", "margin-right: auto");
    }
    const attributes: Record<string, string> = {
      src: `${VIEW_BASE}/${id}/view`,
      "data-privacy-image-id": id,
      "data-blur-type": node.attrs.blurType,
      "data-strength": String(node.attrs.strength),
      "data-privacy-align": textAlign,
      alt: node.attrs.alt || "隐私图片",
      loading: "lazy",
      style: styles.join("; ") + ";",
    };
    if (displayWidth > 0) {
      attributes.width = String(displayWidth);
    }
    return ["img", attributes];
  },

  addNodeView() {
    return VueNodeViewRenderer(PrivacyImageView, {
      stopEvent: ({ event }: { event: Event }) => {
        const target = event.target;
        return (
          target instanceof Element &&
          !!target.closest("input, button, select, textarea, .privacy-image-controls")
        );
      },
    });
  },

  addCommands() {
    return {
      insertPrivacyImage:
        () =>
        ({ chain }) =>
          chain()
            .insertContent({
              type: this.name,
              attrs: { blurType: "gaussian", strength: 60 },
            })
            .run(),
    };
  },

  addOptions() {
    return {
      ...this.parent?.(),
      getToolboxItems({ editor }: { editor: Editor }) {
        return {
          priority: 60,
          component: markRaw(ToolboxItem),
          props: {
            editor,
            icon: markRaw(RiLock2Line),
            title: "隐私图片",
            description: "上传图片，访客只能看到模糊图",
            action: () => {
              editor.chain().focus().insertPrivacyImage().run();
            },
          },
        };
      },
      getCommandMenuItems() {
        return {
          priority: 60,
          icon: markRaw(RiLock2Line),
          title: "隐私图片",
          keywords: ["privacy", "隐私", "模糊", "图片"],
          command: ({ editor, range }: { editor: Editor; range: Range }) => {
            editor
              .chain()
              .focus()
              .deleteRange(range)
              .insertPrivacyImage()
              .run();
          },
        };
      },
    };
  },
});

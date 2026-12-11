/**
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import axios from "axios";
import { axiosInstance } from "@halo-dev/api-client";
import { NodeViewWrapper, nodeViewProps } from "@halo-dev/richtext-editor";
import { Toast, VButton, VDropdown, VDropdownItem, vClosePopper } from "@halo-dev/components";

const props = defineProps(nodeViewProps);

const API_BASE = "/apis/api.privacyimage.halo.run/v1alpha1/privacy-images";

const fileInput = ref<HTMLInputElement>();
const frameRef = ref<HTMLElement>();
const selectedFile = ref<File>();
const localPreviewUrl = ref("");
const editing = ref(false);
const uploading = ref(false);
const reprocessing = ref(false);
const resizing = ref(false);
const errorMessage = ref("");
const displayWidth = ref<number>(Number(props.node.attrs.displayWidth) || 0);
let resizeStartX = 0;
let resizeStartWidth = 0;
let resizeMaxWidth = 0;

const blurType = ref<string>(props.node.attrs.blurType || "gaussian");
const strength = ref<number>(props.node.attrs.strength || 60);
const previewMode = ref(false);

const blurOptions = [
  { value: "gaussian", label: "高斯模糊" },
  { value: "mosaic", label: "马赛克" },
];
const blurTypeLabel = computed(
  () => blurOptions.find((option) => option.value === blurType.value)?.label || "高斯模糊",
);

function chooseBlurType(value: string, reprocessNow = false) {
  if (blurType.value === value) {
    if (reprocessNow) void reprocess();
    return;
  }
  blurType.value = value;
  if (reprocessNow) void reprocess();
}

const imageId = computed<string>(() => props.node.attrs.id || "");
const version = computed<number>(() => Number(props.node.attrs.version || 0));
const viewUrl = computed(() =>
  imageId.value
    ? `${API_BASE}/${imageId.value}/view?preview=${previewMode.value ? 1 : 0}&v=${version.value}`
    : "",
);
const hasImage = computed(() => !!imageId.value);
const frameStyle = computed(() => {
  const style: Record<string, string> =
    displayWidth.value > 0
      ? { width: `${displayWidth.value}px` }
      : { width: "100%" };
  const textAlign = String(props.node.attrs.textAlign || "left");
  if (textAlign === "center") {
    style.marginLeft = "auto";
    style.marginRight = "auto";
  } else if (textAlign === "right") {
    style.marginLeft = "auto";
    style.marginRight = "0";
  } else {
    style.marginLeft = "0";
    style.marginRight = "auto";
  }
  return style;
});

function pickFile(event: Event) {
  const input = event.target as HTMLInputElement;
  selectedFile.value = input.files?.[0];
  if (localPreviewUrl.value) {
    URL.revokeObjectURL(localPreviewUrl.value);
    localPreviewUrl.value = "";
  }
  if (selectedFile.value) {
    localPreviewUrl.value = URL.createObjectURL(selectedFile.value);
  }
  errorMessage.value = "";
}

function clearSelectedFile() {
  selectedFile.value = undefined;
  if (localPreviewUrl.value) {
    URL.revokeObjectURL(localPreviewUrl.value);
    localPreviewUrl.value = "";
  }
  if (fileInput.value) fileInput.value.value = "";
  errorMessage.value = "";
}

function apiErrorMessage(error: unknown) {
  if (axios.isAxiosError(error)) {
    return error.response?.data?.error || error.message;
  }
  return error instanceof Error ? error.message : "操作失败";
}

async function upload() {
  if (!selectedFile.value) {
    errorMessage.value = "请先选择图片";
    return false;
  }
  uploading.value = true;
  errorMessage.value = "";
  try {
    const form = new FormData();
    form.append("file", selectedFile.value);
    form.append("blurType", blurType.value);
    form.append("strength", String(strength.value));
    const { data } = await axiosInstance.post(API_BASE, form);
    props.updateAttributes({
      id: data.id,
      blurType: data.blurType,
      strength: data.strength,
      width: data.width,
      height: data.height,
      alt: selectedFile.value.name,
      version: Date.now(),
    });
    if (localPreviewUrl.value) {
      URL.revokeObjectURL(localPreviewUrl.value);
      localPreviewUrl.value = "";
    }
    Toast.success("隐私图片已生成");
    return true;
  } catch (error) {
    errorMessage.value = apiErrorMessage(error);
    Toast.error(errorMessage.value);
    return false;
  } finally {
    uploading.value = false;
  }
}

async function reprocess() {
  if (!imageId.value) return false;
  reprocessing.value = true;
  errorMessage.value = "";
  try {
    const { data } = await axiosInstance.post(`${API_BASE}/${imageId.value}/reprocess`, {
      blurType: blurType.value,
      strength: strength.value,
    });
    props.updateAttributes({
      blurType: data.blurType,
      strength: data.strength,
      width: data.width,
      height: data.height,
      version: Date.now(),
    });
    Toast.success("模糊效果已更新");
    return true;
  } catch (error) {
    errorMessage.value = apiErrorMessage(error);
    Toast.error(errorMessage.value);
    return false;
  } finally {
    reprocessing.value = false;
  }
}

function startEdit() {
  editing.value = true;
  clearSelectedFile();
}

function cancelEdit() {
  editing.value = false;
  clearSelectedFile();
}

async function saveEdit() {
  const ok = selectedFile.value ? await upload() : await reprocess();
  if (ok) {
    editing.value = false;
    selectedFile.value = undefined;
  }
}

function removeImage() {
  props.deleteNode();
}

function selectNode() {
  const pos = props.getPos();
  if (typeof pos === "number") {
    props.editor.commands.setNodeSelection(pos);
  }
}

function startResize(event: PointerEvent) {
  if (!frameRef.value) return;
  event.preventDefault();
  event.stopPropagation();
  resizing.value = true;
  resizeStartX = event.clientX;
  const rect = frameRef.value.getBoundingClientRect();
  resizeStartWidth = rect.width;
  resizeMaxWidth = frameRef.value.parentElement?.clientWidth || rect.width;
  displayWidth.value = Math.round(rect.width);
  window.addEventListener("pointermove", onResizeMove);
  window.addEventListener("pointerup", stopResize, { once: true });
}

function onResizeMove(event: PointerEvent) {
  if (!resizing.value) return;
  const nextWidth = Math.min(
    resizeMaxWidth,
    Math.max(120, resizeStartWidth + event.clientX - resizeStartX),
  );
  displayWidth.value = Math.round(nextWidth);
}

function stopResize() {
  if (!resizing.value) return;
  resizing.value = false;
  window.removeEventListener("pointermove", onResizeMove);
  props.updateAttributes({ displayWidth: displayWidth.value });
}

onBeforeUnmount(() => {
  window.removeEventListener("pointermove", onResizeMove);
  window.removeEventListener("pointerup", stopResize);
  if (localPreviewUrl.value) {
    URL.revokeObjectURL(localPreviewUrl.value);
  }
});
</script>

<template>
  <NodeViewWrapper
    class="privacy-image-node"
    :class="{ 'is-selected': selected }"
    contenteditable="false"
    draggable="false"
  >
    <input ref="fileInput" type="file" accept="image/*" hidden @change="pickFile" />
    <div v-if="!hasImage" class="privacy-image-upload" @dragstart.stop.prevent>
      <div class="privacy-image-upload-head">
        <strong>隐私图片</strong>
        <span>访客只能看到模糊副本，作者登录后自动显示原图</span>
      </div>
      <button type="button" class="privacy-image-pick" @click="fileInput?.click()">
        {{ selectedFile ? selectedFile.name : "选择本地图片" }}
      </button>
      <div v-if="localPreviewUrl" class="privacy-image-local-preview">
        <button
          type="button"
          class="privacy-image-remove-preview"
          aria-label="移除所选图片"
          title="移除所选图片"
          @click.stop="clearSelectedFile"
        >
          ×
        </button>
        <img :src="localPreviewUrl" alt="待上传图片预览" />
      </div>
      <div class="privacy-image-options">
        <div class="privacy-image-field">
          <span>模糊方式</span>
          <VDropdown placement="bottom-start" :distance="4" popper-class="privacy-image-select-popper-wrap">
            <button type="button" class="privacy-image-select">
              {{ blurTypeLabel }}
              <svg width="10" height="10" viewBox="0 0 10 10" aria-hidden="true">
                <path d="M1 3.5 5 7.5 9 3.5" fill="none" stroke="currentColor" stroke-width="1.2" />
              </svg>
            </button>
            <template #popper>
              <div class="privacy-image-select-popper">
                <VDropdownItem
                  v-for="option in blurOptions"
                  :key="option.value"
                  :selected="blurType === option.value"
                  v-close-popper
                  @click="chooseBlurType(option.value)"
                >
                  <span class="privacy-image-select-check">
                    {{ blurType === option.value ? "✓" : "" }}
                  </span>
                  {{ option.label }}
                </VDropdownItem>
              </div>
            </template>
          </VDropdown>
        </div>
        <label>
          隐私强度 {{ strength }}
          <input v-model.number="strength" type="range" min="20" max="100" />
        </label>
      </div>
      <p class="privacy-image-hint">
        隐私强度最低 20；马赛克块约 3–15px，强度越高越安全。
      </p>
      <p v-if="errorMessage" class="privacy-image-error">{{ errorMessage }}</p>
      <VButton size="sm" type="secondary" :loading="uploading" @click="upload">
        上传并生成模糊图
      </VButton>
    </div>

    <div v-else class="privacy-image-preview">
      <div ref="frameRef" class="privacy-image-frame" :style="frameStyle" @click.stop="selectNode">
        <img :src="viewUrl" :alt="node.attrs.alt || '隐私图片'" />
        <button
          type="button"
          class="privacy-image-resize-handle"
          aria-label="调整图片大小"
          title="拖动调整图片大小"
          @pointerdown="startResize"
          @dragstart.stop.prevent
        ></button>
      </div>
      <div class="privacy-image-controls" @dragstart.stop.prevent>
        <div class="privacy-image-note">作者登录后显示原图 · 访客看到模糊图</div>
        <div class="privacy-image-field">
          <span>方式</span>
          <VDropdown placement="bottom-start" :distance="4" popper-class="privacy-image-select-popper-wrap">
            <button type="button" class="privacy-image-select" :disabled="reprocessing">
              {{ blurTypeLabel }}
              <svg width="10" height="10" viewBox="0 0 10 10" aria-hidden="true">
                <path d="M1 3.5 5 7.5 9 3.5" fill="none" stroke="currentColor" stroke-width="1.2" />
              </svg>
            </button>
            <template #popper>
              <div class="privacy-image-select-popper">
                <VDropdownItem
                  v-for="option in blurOptions"
                  :key="option.value"
                  :selected="blurType === option.value"
                  v-close-popper
                  @click="chooseBlurType(option.value, true)"
                >
                  <span class="privacy-image-select-check">
                    {{ blurType === option.value ? "✓" : "" }}
                  </span>
                  {{ option.label }}
                </VDropdownItem>
              </div>
            </template>
          </VDropdown>
        </div>
        <label>
          隐私强度 {{ strength }}
          <input
            v-model.number="strength"
            type="range"
            min="20"
            max="100"
            :disabled="reprocessing"
            @change="reprocess"
          />
        </label>
        <label class="privacy-image-preview-toggle">
          <input v-model="previewMode" type="checkbox" />
          预览访客效果
        </label>
        <button
          v-if="!editing"
          type="button"
          class="privacy-image-edit-btn"
          @click="startEdit"
        >
          编辑隐私图片
        </button>
        <button
          v-if="!editing"
          type="button"
          class="privacy-image-refresh"
          :disabled="reprocessing"
          @click="reprocess"
        >
          {{ reprocessing ? "生成中…" : "重新生成" }}
        </button>
        <button v-if="!editing" type="button" class="privacy-image-delete" @click="removeImage">删除</button>
      </div>
      <p v-if="errorMessage" class="privacy-image-error">{{ errorMessage }}</p>
      <div v-if="editing" class="privacy-image-edit">
        <div class="privacy-image-edit-row">
          <button type="button" class="privacy-image-edit-pick" @click="fileInput?.click()">
            选择替换图片
          </button>
          <span>{{ selectedFile ? selectedFile.name : "不选图片则只重新生成模糊效果" }}</span>
        </div>
        <div v-if="localPreviewUrl" class="privacy-image-local-preview">
          <button
            type="button"
            class="privacy-image-remove-preview"
            aria-label="移除所选图片"
            title="移除所选图片"
            @click.stop="clearSelectedFile"
          >
            ×
          </button>
          <img :src="localPreviewUrl" alt="替换图片预览" />
        </div>
        <div class="privacy-image-edit-actions">
          <button type="button" class="privacy-image-edit-cancel" @click="cancelEdit">
            取消
          </button>
          <button
            type="button"
            class="privacy-image-edit-save"
            :disabled="uploading || reprocessing"
            @click="saveEdit"
          >
            {{ uploading || reprocessing ? "处理中…" : "保存" }}
          </button>
        </div>
      </div>
    </div>
  </NodeViewWrapper>
</template>

<style scoped>
.privacy-image-node {
  margin: 12px 0;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
}
.privacy-image-node.is-selected {
  border-color: #94a3b8;
  box-shadow: 0 0 0 2px rgba(148, 163, 184, 0.18);
}
.privacy-image-upload {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
}
.privacy-image-upload-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.privacy-image-upload-head strong {
  font-size: 15px;
  color: #111827;
}
.privacy-image-upload-head span {
  color: #6b7280;
  font-size: 12px;
}
.privacy-image-pick {
  width: 100%;
  padding: 18px;
  border: 1px dashed #cbd5e1;
  border-radius: 9px;
  background: #f8fafc;
  color: #475569;
  cursor: pointer;
}
.privacy-image-local-preview {
  position: relative;
  display: flex;
  justify-content: center;
  padding: 8px;
  border-radius: 9px;
  background: #f8fafc;
}
.privacy-image-remove-preview {
  position: absolute;
  top: 8px;
  right: 8px;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  padding: 0;
  border: 1px solid rgba(255, 255, 255, 0.7);
  border-radius: 50%;
  background: rgba(15, 23, 42, 0.72);
  color: #fff;
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
}
.privacy-image-remove-preview:hover {
  background: rgba(15, 23, 42, 0.9);
}
.privacy-image-local-preview img {
  max-width: 100%;
  max-height: 260px;
  object-fit: contain;
  border-radius: 6px;
}
.privacy-image-options {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}
.privacy-image-options label,
.privacy-image-controls label,
.privacy-image-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #475569;
  font-size: 12px;
}
.privacy-image-select {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 8px;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  background: #fff;
  color: #334155;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-select:hover {
  border-color: #94a3b8;
}
.privacy-image-select:disabled {
  opacity: 0.5;
  cursor: default;
}
.privacy-image-select-popper {
  min-width: 120px;
  padding: 0;
  border: 0;
  border-radius: 8px;
  background: transparent;
  box-shadow: none;
}
:global(.privacy-image-select-popper-wrap .v-popper__inner) {
  padding: 4px;
  border: 0;
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.16);
}
:global(.privacy-image-select-popper-wrap .v-popper__arrow-container) {
  display: none;
}
.privacy-image-select-popper :deep(.dropdown-item-wrapper) {
  min-width: 0;
  justify-content: flex-start;
  gap: 6px;
  padding: 6px 10px;
  font-size: 12px;
  border-radius: 6px;
}
.privacy-image-select-check {
  width: 12px;
  color: #2563eb;
  font-size: 12px;
  line-height: 1;
}
.privacy-image-options input[type="range"],
.privacy-image-controls input[type="range"] {
  width: 120px;
}
.privacy-image-preview img {
  display: block;
  width: 100%;
  max-height: 520px;
  object-fit: contain;
  background: #f3f4f6;
}
.privacy-image-frame {
  position: relative;
  display: block;
  max-width: 100%;
}
.privacy-image-resize-handle {
  position: absolute;
  right: -6px;
  bottom: -6px;
  z-index: 2;
  width: 14px;
  height: 14px;
  padding: 0;
  border: 2px solid #fff;
  border-radius: 50%;
  background: #2563eb;
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.35);
  cursor: nwse-resize;
  touch-action: none;
}
.privacy-image-controls {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border-top: 1px solid #eef0f3;
}
.privacy-image-note {
  flex: 1;
  min-width: 180px;
  color: #6b7280;
  font-size: 12px;
}
.privacy-image-delete {
  margin-left: auto;
  padding: 0;
  border: 0;
  background: none;
  color: #d14343;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-refresh {
  margin-left: 0;
  padding: 0;
  border: 0;
  background: none;
  color: #475569;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-edit-btn {
  margin-left: auto;
  padding: 0;
  border: 0;
  background: none;
  color: #2563eb;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-edit {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 14px;
  border-top: 1px solid #eef0f3;
  background: #f8fafc;
}
.privacy-image-edit-row {
  display: flex;
  align-items: center;
  gap: 10px;
  color: #64748b;
  font-size: 12px;
}
.privacy-image-edit-pick {
  padding: 5px 10px;
  border: 1px solid #cbd5e1;
  border-radius: 6px;
  background: #fff;
  color: #334155;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-edit-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
.privacy-image-edit-cancel,
.privacy-image-edit-save {
  padding: 5px 12px;
  border: 1px solid #cbd5e1;
  border-radius: 6px;
  background: #fff;
  color: #334155;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.privacy-image-edit-save {
  border-color: #111827;
  background: #111827;
  color: #fff;
}
.privacy-image-edit-save:disabled {
  opacity: 0.5;
  cursor: default;
}
.privacy-image-refresh:disabled {
  opacity: 0.5;
  cursor: default;
}
.privacy-image-refresh + .privacy-image-delete {
  margin-left: 0;
}
.privacy-image-error {
  margin: 0;
  color: #d14343;
  font-size: 12px;
}
.privacy-image-hint {
  margin: 0;
  color: #6b7280;
  font-size: 11px;
}
</style>





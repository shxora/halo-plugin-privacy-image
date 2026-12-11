<script setup lang="ts">
import { computed, ref } from "vue";
import axios from "axios";
import { axiosInstance } from "@halo-dev/api-client";
import { NodeViewWrapper, nodeViewProps } from "@halo-dev/richtext-editor";
import { Toast, VButton } from "@halo-dev/components";

const props = defineProps(nodeViewProps);

const API_BASE = "/apis/api.privacyimage.halo.run/v1alpha1/privacy-images";

const fileInput = ref<HTMLInputElement>();
const selectedFile = ref<File>();
const uploading = ref(false);
const reprocessing = ref(false);
const errorMessage = ref("");

const blurType = ref<string>(props.node.attrs.blurType || "gaussian");
const strength = ref<number>(props.node.attrs.strength || 60);
const previewMode = ref(false);

const imageId = computed<string>(() => props.node.attrs.id || "");
const version = computed<number>(() => Number(props.node.attrs.version || 0));
const viewUrl = computed(() =>
  imageId.value
    ? `${API_BASE}/${imageId.value}/view?preview=${previewMode.value ? 1 : 0}&v=${version.value}`
    : "",
);
const hasImage = computed(() => !!imageId.value);

function pickFile(event: Event) {
  const input = event.target as HTMLInputElement;
  selectedFile.value = input.files?.[0];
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
    return;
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
    Toast.success("隐私图片已生成");
  } catch (error) {
    errorMessage.value = apiErrorMessage(error);
    Toast.error(errorMessage.value);
  } finally {
    uploading.value = false;
  }
}

async function reprocess() {
  if (!imageId.value) return;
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
  } catch (error) {
    errorMessage.value = apiErrorMessage(error);
    Toast.error(errorMessage.value);
  } finally {
    reprocessing.value = false;
  }
}

function removeImage() {
  props.deleteNode();
}
</script>

<template>
  <NodeViewWrapper
    class="privacy-image-node"
    :class="{ 'is-selected': selected }"
    contenteditable="false"
  >
    <div v-if="!hasImage" class="privacy-image-upload">
      <div class="privacy-image-upload-head">
        <strong>隐私图片</strong>
        <span>访客只能看到模糊副本，作者登录后自动显示原图</span>
      </div>
      <input ref="fileInput" type="file" accept="image/*" hidden @change="pickFile" />
      <button type="button" class="privacy-image-pick" @click="fileInput?.click()">
        {{ selectedFile ? selectedFile.name : "选择本地图片" }}
      </button>
      <div class="privacy-image-options">
        <label>
          模糊方式
          <select v-model="blurType">
            <option value="gaussian">高斯模糊</option>
            <option value="mosaic">马赛克</option>
          </select>
        </label>
        <label>
          模糊程度 {{ strength }}
          <input v-model.number="strength" type="range" min="1" max="100" />
        </label>
      </div>
      <p v-if="errorMessage" class="privacy-image-error">{{ errorMessage }}</p>
      <VButton size="sm" type="secondary" :loading="uploading" @click="upload">
        上传并生成模糊图
      </VButton>
    </div>

    <div v-else class="privacy-image-preview">
      <img :src="viewUrl" :alt="node.attrs.alt || '隐私图片'" />
      <div class="privacy-image-controls">
        <div class="privacy-image-note">作者登录后显示原图 · 访客看到模糊图</div>
        <label>
          方式
          <select v-model="blurType" :disabled="reprocessing" @change="reprocess">
            <option value="gaussian">高斯模糊</option>
            <option value="mosaic">马赛克</option>
          </select>
        </label>
        <label>
          程度 {{ strength }}
          <input
            v-model.number="strength"
            type="range"
            min="1"
            max="100"
            :disabled="reprocessing"
            @change="reprocess"
          />
        </label>
        <label class="privacy-image-preview-toggle">
          <input v-model="previewMode" type="checkbox" />
          预览访客效果
        </label>
        <button type="button" class="privacy-image-delete" @click="removeImage">删除</button>
      </div>
      <p v-if="errorMessage" class="privacy-image-error">{{ errorMessage }}</p>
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
.privacy-image-options {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}
.privacy-image-options label,
.privacy-image-controls label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #475569;
  font-size: 12px;
}
.privacy-image-options select,
.privacy-image-controls select {
  padding: 4px 6px;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  background: #fff;
  font: inherit;
  font-size: 12px;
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
.privacy-image-error {
  margin: 0;
  color: #d14343;
  font-size: 12px;
}
</style>

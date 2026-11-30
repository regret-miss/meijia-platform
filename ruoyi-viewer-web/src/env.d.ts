/// <reference types="vite/client" />
/// <reference types="@webgpu/types" />

interface ImportMetaEnv {
  readonly VITE_API_BASE?: string;
  /** 稳妥轨（MediaPipe）的 hand_landmarker.task 地址，留空则取官方地址 */
  readonly VITE_HAND_LANDMARKER_MODEL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}

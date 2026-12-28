/** 头像上传的客户端前置校验（与后端限制保持一致：JPG/PNG/WebP、≤2MB） */

/** 头像大小上限：2MB（后端 app.avatar.max-size-kb 默认 2048） */
export const AVATAR_MAX_BYTES = 2 * 1024 * 1024;

/** 允许的图片 MIME 类型 */
export const AVATAR_ALLOWED_TYPES = ["image/jpeg", "image/png", "image/webp"];

/** 头像上传说明（服务端存储，跨设备同步） */
export const AVATAR_UPLOAD_HINT =
  "支持 JPG/PNG/WebP，≤2MB；上传到服务器（OSS/服务端），换设备可同步";

/**
 * 校验头像文件；通过返回空字符串，否则返回中文错误提示。
 * 服务端还会再次校验（类型、大小、内容），前端校验仅用于提前反馈。
 */
export function validateAvatarFile(file: File): string {
  const type = (file.type || "").toLowerCase();
  if (!AVATAR_ALLOWED_TYPES.includes(type)) {
    return "仅支持 JPG、PNG、WebP 格式的图片";
  }
  if (file.size > AVATAR_MAX_BYTES) {
    return "图片大小不能超过 2MB";
  }
  if (file.size <= 0) {
    return "图片内容为空，请重新选择";
  }
  return "";
}

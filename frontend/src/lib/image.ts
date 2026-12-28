/**
 * 客户端图片压缩（头像 / 封面）。
 *
 * 手机原图动辄 3–8MB，弱网下上传慢且耗流量。这里在浏览器端按最长边缩放并用 JPEG 重新编码，
 * 再交给现有 /files/upload 接口；任何不支持/失败场景都回退为原文件，不影响正常上传。
 * 动图 GIF 与 SVG 不处理，避免破坏动画或矢量内容。
 */
export interface CompressImageOptions {
  /** 最长边像素上限 */
  maxEdge?: number
  /** JPEG 质量 0–1 */
  quality?: number
  /** 小于该体积的文件直接跳过（字节） */
  minBytes?: number
}

export async function compressImage(
  file: File,
  { maxEdge = 1920, quality = 0.85, minBytes = 500 * 1024 }: CompressImageOptions = {},
): Promise<File> {
  if (
    typeof document === 'undefined' ||
    !file.type.startsWith('image/') ||
    file.type === 'image/gif' ||
    file.type === 'image/svg+xml' ||
    file.size <= minBytes
  ) {
    return file
  }

  try {
    // 优先用 createImageBitmap；旧浏览器回退到 <img>
    let width = 0
    let height = 0
    let drawable: ImageBitmap | HTMLImageElement
    if (typeof createImageBitmap === 'function') {
      const bitmap = await createImageBitmap(file)
      drawable = bitmap
      width = bitmap.width
      height = bitmap.height
    } else {
      const image = await loadImage(file)
      drawable = image
      width = image.naturalWidth
      height = image.naturalHeight
    }
    if (!width || !height) return file

    const scale = Math.min(1, maxEdge / Math.max(width, height))
    const targetWidth = Math.max(1, Math.round(width * scale))
    const targetHeight = Math.max(1, Math.round(height * scale))

    const canvas = document.createElement('canvas')
    canvas.width = targetWidth
    canvas.height = targetHeight
    const ctx = canvas.getContext('2d')
    if (!ctx) {
      if (typeof ImageBitmap !== 'undefined' && drawable instanceof ImageBitmap) drawable.close()
      return file
    }
    // 透明 PNG 转 JPEG 时铺白底，避免透明区域变黑
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, targetWidth, targetHeight)
    ctx.drawImage(drawable, 0, 0, targetWidth, targetHeight)
    if (typeof ImageBitmap !== 'undefined' && drawable instanceof ImageBitmap) drawable.close()

    const blob = await new Promise<Blob | null>((resolve) => {
      canvas.toBlob(resolve, 'image/jpeg', quality)
    })
    if (!blob || blob.size >= file.size) return file

    const baseName = file.name.replace(/\.[^.]+$/, '')
    return new File([blob], `${baseName}.jpg`, {
      type: 'image/jpeg',
      lastModified: Date.now(),
    })
  } catch {
    return file
  }
}

function loadImage(file: File): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const image = new Image()
    image.onload = () => {
      URL.revokeObjectURL(url)
      resolve(image)
    }
    image.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('image load failed'))
    }
    image.src = url
  })
}

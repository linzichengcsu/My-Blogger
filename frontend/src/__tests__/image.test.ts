import { describe, expect, it } from 'vitest'
import { compressImage } from '@/lib/image'

describe('compressImage', () => {
  it('非图片文件原样返回', async () => {
    const file = new File(['hello'], 'note.txt', { type: 'text/plain' })
    await expect(compressImage(file, { minBytes: 0 })).resolves.toBe(file)
  })

  it('GIF 不压缩，避免破坏动画', async () => {
    const file = new File(['gif'], 'anim.gif', { type: 'image/gif' })
    await expect(compressImage(file, { minBytes: 0 })).resolves.toBe(file)
  })

  it('小于 minBytes 的图片直接跳过', async () => {
    const file = new File(['tiny'], 'tiny.png', { type: 'image/png' })
    await expect(compressImage(file, { minBytes: 1024 })).resolves.toBe(file)
  })
})

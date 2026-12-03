/**
 * 写操作（保存 / 发布 / 删除 / 上传等）的通用封装。
 * - run 负责置位 loading 并在 finally 复位
 * - 失败时若有 onError 则回调（页面负责提示文案），否则抛给调用方
 * - loading 以计数形式实现，多个动作并发时不会提前复位
 */
import { useCallback, useEffect, useRef, useState } from 'react'

export interface AsyncActionResult {
  loading: boolean
  run: <T>(fn: () => Promise<T>) => Promise<T | undefined>
}

export function useAsyncAction(onError?: (error: unknown) => void): AsyncActionResult {
  const [pending, setPending] = useState(0)
  const mountedRef = useRef(true)
  const onErrorRef = useRef(onError)

  onErrorRef.current = onError

  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  const run = useCallback(async <T>(fn: () => Promise<T>): Promise<T | undefined> => {
    setPending((count) => count + 1)
    try {
      return await fn()
    } catch (error) {
      if (onErrorRef.current) {
        onErrorRef.current(error)
        return undefined
      }
      throw error
    } finally {
      if (mountedRef.current) setPending((count) => count - 1)
    }
  }, [])

  return { loading: pending > 0, run }
}

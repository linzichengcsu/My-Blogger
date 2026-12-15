/**
 * “我的收藏夹” Hook：加载全部收藏夹 + 创建 / 删除（成功后自动刷新）。
 * 与 ProfilePage 原行为一致：进入即加载全部，关键词过滤由页面在本地完成。
 * 加载失败通过 onError 回调交给页面提示文案。
 */
import { useCallback, useEffect, useRef } from 'react'
import { createCategory, deleteCategory, getMyCategories } from '@/api'
import { useAsyncData } from './useAsyncData'
import type { CategoryDTO, CategoryRequest } from '@/types'

export interface MyCategoriesOptions {
  onError?: (error: unknown) => void
}

export interface MyCategoriesResult {
  list: CategoryDTO[]
  loading: boolean
  reload: () => void
  create: (data: CategoryRequest) => Promise<void>
  remove: (id: number) => Promise<void>
}

export function useMyCategories(options: MyCategoriesOptions = {}): MyCategoriesResult {
  const { data, loading, error, reload } = useAsyncData(() => getMyCategories(), [])
  const onErrorRef = useRef(options.onError)

  onErrorRef.current = options.onError

  useEffect(() => {
    if (!error) return
    onErrorRef.current?.(error)
  }, [error])

  const create = useCallback(
    async (values: CategoryRequest) => {
      await createCategory(values)
      reload()
    },
    [reload],
  )

  const remove = useCallback(
    async (id: number) => {
      await deleteCategory(id)
      reload()
    },
    [reload],
  )

  return { list: data ?? [], loading, reload, create, remove }
}

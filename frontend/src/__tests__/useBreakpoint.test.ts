import { afterEach, describe, expect, it } from 'vitest'
import { act, renderHook } from '@testing-library/react'
import { resolveBreakpoint, useIsMobile } from '@/hooks/useBreakpoint'

const originalWidth = window.innerWidth

function setWidth(width: number) {
  Object.defineProperty(window, 'innerWidth', { configurable: true, writable: true, value: width })
  window.dispatchEvent(new Event('resize'))
}

afterEach(() => {
  Object.defineProperty(window, 'innerWidth', { configurable: true, writable: true, value: originalWidth })
})

describe('resolveBreakpoint', () => {
  it('按规划文档 5.4 划分 xs/sm/md/lg', () => {
    expect(resolveBreakpoint(375)).toBe('xs')
    expect(resolveBreakpoint(575)).toBe('xs')
    expect(resolveBreakpoint(576)).toBe('sm')
    expect(resolveBreakpoint(767)).toBe('sm')
    expect(resolveBreakpoint(768)).toBe('md')
    expect(resolveBreakpoint(1023)).toBe('md')
    expect(resolveBreakpoint(1024)).toBe('lg')
  })
})

describe('useIsMobile', () => {
  it('窄屏为移动端，桌面宽度为 false', () => {
    setWidth(390)
    const { result } = renderHook(() => useIsMobile())
    expect(result.current).toBe(true)
  })

  it('窗口变宽后实时切换为非移动端', () => {
    setWidth(390)
    const { result } = renderHook(() => useIsMobile())
    expect(result.current).toBe(true)
    act(() => setWidth(1280))
    expect(result.current).toBe(false)
  })
})

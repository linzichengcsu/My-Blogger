import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import MobileArticleCard from '@/components/mobile/MobileArticleCard'

function renderCard() {
  return render(
    <MemoryRouter>
      <MobileArticleCard
        article={{
          id: 1,
          publicId: 'pub-1',
          title: '移动端适配指南',
          summary: '从安全区到无限滚动',
          coverImage: 'uploads/cover.png',
          createdAt: '2026-12-20T10:00:00+08:00',
          categories: [{ id: 1, name: '前端' }],
          tags: ['React'],
          likeCount: 12,
          commentCount: 3,
          author: { id: 10, publicId: 'pub-user', username: 'u', displayName: '作者A' },
        }}
      />
    </MemoryRouter>,
  )
}

describe('MobileArticleCard', () => {
  it('渲染标题、作者、摘要与互动数据', () => {
    renderCard()

    expect(screen.getByRole('heading', { name: '移动端适配指南' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '作者A' })).toHaveAttribute('href', '/u/pub-user')
    expect(screen.getByText('从安全区到无限滚动')).toBeInTheDocument()
    expect(screen.getByLabelText('点赞 12')).toBeInTheDocument()
    expect(screen.getByLabelText('评论 3')).toBeInTheDocument()
  })

  it('封面补 /api 前缀并懒加载', () => {
    renderCard()
    const image = screen.getByAltText('移动端适配指南') as HTMLImageElement

    expect(image).toHaveAttribute('src', '/api/uploads/cover.png')
    expect(image).toHaveAttribute('loading', 'lazy')
  })

  it('搜索关键词在标题中高亮', () => {
    render(
      <MemoryRouter>
        <MobileArticleCard
          article={{ id: 2, publicId: 'p2', title: '移动端 H5 适配', author: { id: 1, username: 'u' } }}
          highlight="移动端"
        />
      </MemoryRouter>,
    )

    expect(screen.getByText('移动端', { selector: 'mark' })).toBeInTheDocument()
  })
})

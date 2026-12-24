/**
 * 搜索关键词高亮（大小写不敏感，自动转义正则特殊字符）。
 */
import { Fragment, useMemo } from 'react'

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

export default function HighlightText({ text, keyword }: { text?: string | null; keyword?: string }) {
  const value = text ?? ''
  const query = keyword?.trim() ?? ''

  const parts = useMemo(() => {
    if (!query) return [value]
    const pattern = new RegExp(`(${escapeRegExp(query)})`, 'gi')
    return value.split(pattern).filter((part) => part !== '')
  }, [value, query])

  if (!query) return <>{value}</>

  return (
    <>
      {parts.map((part, index) =>
        part.toLowerCase() === query.toLowerCase() ? (
          <mark key={`${part}-${index}`} className="mobile-highlight">
            {part}
          </mark>
        ) : (
          <Fragment key={`${part}-${index}`}>{part}</Fragment>
        ),
      )}
    </>
  )
}

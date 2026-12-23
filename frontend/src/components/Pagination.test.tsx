import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { pageItems } from './pageItems'
import Pagination from './Pagination'

const page = (number: number, totalPages: number) => ({
  content: [],
  number,
  size: 10,
  totalElements: totalPages * 10,
  totalPages,
  first: number === 0,
  last: number === totalPages - 1,
})

// 화면에 보이는 번호(1부터)와 줄임표
const shown = (current: number, total: number) => pageItems(current, total).map((i) => (i === null ? '…' : i + 1))

describe('페이지 번호', () => {
  it('7쪽까지는 모두 보인다', () => {
    expect(shown(0, 7)).toEqual([1, 2, 3, 4, 5, 6, 7])
  })

  it('많으면 처음·끝과 지금 페이지 앞뒤만 보이고 사이는 줄인다', () => {
    expect(shown(9, 30)).toEqual([1, '…', 9, 10, 11, '…', 30])
  })

  it('처음이나 끝 가까이에서도 7칸을 채운다', () => {
    expect(shown(0, 30)).toEqual([1, 2, 3, 4, 5, '…', 30])
    expect(shown(3, 30)).toEqual([1, 2, 3, 4, 5, '…', 30])
    expect(shown(29, 30)).toEqual([1, '…', 26, 27, 28, 29, 30])
    expect(shown(26, 30)).toEqual([1, '…', 26, 27, 28, 29, 30])
  })

  it('줄임표는 버튼이 아니고, 번호를 누르면 그 페이지로 간다', async () => {
    const onChange = vi.fn()
    render(<Pagination page={page(9, 30)} onChange={onChange} />)

    // 이전 + 번호 5개 + 다음
    expect(screen.getAllByRole('button')).toHaveLength(7)
    expect(screen.getByRole('button', { name: '10' })).toHaveAttribute('aria-current', 'page')

    await userEvent.click(screen.getByRole('button', { name: '30' }))
    expect(onChange).toHaveBeenCalledWith(29)
  })
})

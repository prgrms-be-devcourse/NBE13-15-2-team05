import { useQuery } from '@tanstack/react-query'
import { endpoints } from '@/lib/endpoints'
import type { CategoryNode } from '@/lib/types'

export const categoriesKey = ['categories'] as const

/** 카테고리 트리 (대분류 → 소분류). 거의 안 바뀌므로 5분 동안 다시 받지 않는다 */
export function useCategoryTree() {
  return useQuery({ queryKey: categoriesKey, queryFn: endpoints.categories.tree, staleTime: 5 * 60_000 })
}

/**
 * 목록 필터용 선택지. 대분류를 고르면 소분류 경매까지 함께 보인다(백엔드가 하위 id를 포함해 찾는다).
 * 네이티브 select라 들여쓰기로 단계를 보여준다
 */
export function categoryFilterOptions(tree: CategoryNode[] | undefined) {
  return (tree ?? []).flatMap((root) => [
    { value: String(root.id), label: `${root.name} 전체` },
    ...root.children.map((c) => ({ value: String(c.id), label: `   · ${c.name}` })),
  ])
}

/** 소분류 id로 대분류를 찾는다. 경매 수정 화면에서 처음 선택값을 채울 때 쓴다 */
export function findParentOf(tree: CategoryNode[] | undefined, leafId: number | null): CategoryNode | undefined {
  if (leafId === null) return undefined
  return tree?.find((root) => root.children.some((c) => c.id === leafId))
}

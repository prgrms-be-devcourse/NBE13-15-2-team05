import { useQuery } from '@tanstack/react-query'
import { endpoints } from '@/lib/endpoints'
import type { CategoryNode } from '@/lib/types'

export const categoriesKey = ['categories'] as const

/** 카테고리 트리 (대분류 → 소분류). 거의 안 바뀌므로 5분 동안 다시 받지 않는다 */
export function useCategoryTree() {
  return useQuery({ queryKey: categoriesKey, queryFn: endpoints.categories.tree, staleTime: 5 * 60_000 })
}

/** 소분류 id로 대분류를 찾는다. 경매 수정 화면에서 처음 선택값을 채울 때 쓴다 */
export function findParentOf(tree: CategoryNode[] | undefined, leafId: number | null): CategoryNode | undefined {
  if (leafId === null) return undefined
  return tree?.find((root) => root.children.some((c) => c.id === leafId))
}

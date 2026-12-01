/** 목록 정렬 옵션. 백엔드 Pageable의 sort 값(필드,방향)을 그대로 쓴다 */
export const priceSorts = (priceField: string, recentField: string) => [
  { value: `${recentField},desc`, label: '최신순' },
  { value: `${priceField},desc`, label: '금액 높은순' },
  { value: `${priceField},asc`, label: '금액 낮은순' },
]

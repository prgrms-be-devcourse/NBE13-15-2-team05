import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { FullPageSpinner } from '@/auth/guards'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import { Field, Input, Textarea } from '@/components/ui/input'
import { Card, PageHeader } from '@/components/ui/misc'
import { AuctionCard } from '@/features/auctions/AuctionCard'
import { findParentOf, useCategoryTree } from '@/features/categories/useCategories'
import { ImageUploader, MAX_IMAGES } from '@/features/images/ImageUploader'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { estimateFee, num, parseAmount, won } from '@/lib/format'

const DURATIONS = [1, 3, 5, 7, 14]
type Errors = Partial<Record<'categoryId' | 'title' | 'description' | 'startPrice' | 'buyNowPrice' | 'imageUrls' | 'durationDays', string>>

export function AuctionFormPage() {
  const { id } = useParams()
  const editId = id ? Number(id) : null
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const categories = useCategoryTree()
  const existing = useQuery({ queryKey: ['auction', editId], queryFn: () => endpoints.auctions.get(editId!), enabled: editId !== null })

  /** 대분류는 소분류를 고르기 위한 단계일 뿐, 경매는 소분류에만 단다 (R-91) */
  const [rootId, setRootId] = useState<number | null>(null)
  const [categoryId, setCategoryId] = useState<number | null>(null)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [startPrice, setStartPrice] = useState('')
  const [buyNowPrice, setBuyNowPrice] = useState('')
  const [durationDays, setDurationDays] = useState(7)
  const [images, setImages] = useState<string[]>([])
  const [uploading, setUploading] = useState(false)
  const [errors, setErrors] = useState<Errors>({})

  useEffect(() => {
    const a = existing.data
    if (!a) return
    setCategoryId(a.category.id)
    setTitle(a.title)
    setDescription(a.description)
    setStartPrice(num(a.startPrice))
    setBuyNowPrice(a.buyNowPrice ? num(a.buyNowPrice) : '')
    setImages(a.imageUrls)
  }, [existing.data])

  // 수정 화면: 소분류가 정해지면 그 대분류를 첫 단계에 채운다
  useEffect(() => {
    if (rootId === null && categoryId !== null) setRootId(findParentOf(categories.data, categoryId)?.id ?? null)
  }, [categories.data, categoryId, rootId])

  const start = parseAmount(startPrice)
  const buyNow = parseAmount(buyNowPrice)

  const validate = (): Errors => {
    const e: Errors = {}
    if (!categoryId) e.categoryId = rootId ? '세부 카테고리까지 골라 주세요.' : '카테고리를 골라 주세요.'
    if (!title.trim()) e.title = '제목을 입력해 주세요.'
    else if (title.length > 100) e.title = '제목은 100자 이하예요.'
    if (!description.trim()) e.description = '상품 설명을 입력해 주세요.'
    if (!start || start < 1000 || start % 100 !== 0) e.startPrice = '시작가는 1,000원 이상, 100원 단위예요.'
    if (buyNow !== null) {
      if (buyNow % 100 !== 0) e.buyNowPrice = '100원 단위로 입력해 주세요.'
      else if (start && buyNow <= start) e.buyNowPrice = '즉시구매가는 시작가보다 커야 해요.'
    }
    if (images.length < 1) e.imageUrls = '사진을 1장 이상 넣어 주세요.'
    return e
  }

  const save = useMutation({
    mutationFn: async () => {
      const body = {
        categoryId: categoryId!,
        title: title.trim(),
        description: description.trim(),
        startPrice: start!,
        buyNowPrice: buyNow,
        imageUrls: images,
      }
      if (editId) {
        await endpoints.auctions.update(editId, body)
        return editId
      }
      const res = await endpoints.auctions.create({ ...body, durationDays })
      return res.auctionId
    },
    onSuccess: (auctionId) => {
      queryClient.invalidateQueries({ queryKey: ['auctions'] })
      queryClient.invalidateQueries({ queryKey: ['auction', auctionId] })
      toast.success(editId ? '경매를 수정했어요' : '경매를 등록했어요. 입찰이 오면 알려드릴게요')
      navigate(`/auctions/${auctionId}`, { replace: true })
    },
    onError: (err) => {
      if (!(err instanceof ApiError)) return toast.error(err.message)
      const map: Record<string, keyof Errors> = {
        PRICE_UNIT_INVALID: 'startPrice',
        BUY_NOW_PRICE_INVALID: 'buyNowPrice',
        IMAGE_COUNT_INVALID: 'imageUrls',
        AUCTION_PERIOD_INVALID: 'durationDays',
        CATEGORY_NOT_FOUND: 'categoryId',
        CATEGORY_NOT_LEAF: 'categoryId',
        IMAGE_NOT_OWNER: 'imageUrls',
        IMAGE_ALREADY_ATTACHED: 'imageUrls',
      }
      const field = map[err.code]
      if (field) setErrors({ [field]: err.message })
      else if (err.fieldErrors.length) setErrors(Object.fromEntries(err.fieldErrors.map((f) => [f.field, f.reason])) as Errors)
      else toast.error(err.message)
    },
  })

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    const v = validate()
    setErrors(v)
    if (Object.keys(v).length) {
      document.querySelector('[aria-invalid="true"]')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
      return
    }
    if (uploading) return toast.info('사진을 올리는 중이에요. 끝나면 다시 눌러 주세요')
    save.mutate()
  }

  if (editId && existing.isPending) return <FullPageSpinner />
  if (editId && existing.data && (!existing.data.mine || existing.data.bidCount > 0 || existing.data.status !== 'ACTIVE')) {
    return <p className="py-20 text-center text-ink-muted">입찰이 있거나 끝난 경매, 남의 경매는 수정할 수 없어요.</p>
  }

  const fee = start ? estimateFee(start) : 0
  const root = categories.data?.find((c) => c.id === rootId)
  const categoryName = root?.children.find((c) => c.id === categoryId)?.name ?? '카테고리'

  return (
    <div>
      <PageHeader title={editId ? '경매 수정' : '경매 등록'} description={editId ? '입찰이 들어오기 전까지만 바꿀 수 있어요.' : '사진과 가격을 정하면 바로 경매가 시작돼요.'} />
      <form onSubmit={onSubmit} noValidate className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
        <div className="space-y-6">
          <Card className="space-y-5 p-5 sm:p-6">
            <h2 className="text-base font-bold">기본 정보</h2>
            <Field label="카테고리" error={errors.categoryId} hint="대분류를 고른 뒤 세부 카테고리를 골라 주세요" required>
              {(p) => (
                <>
                  <div className="grid grid-cols-2 gap-2">
                    <Select
                      {...p}
                      aria-label="대분류"
                      placeholder="대분류"
                      value={rootId ? String(rootId) : ''}
                      onChange={(e) => {
                        setRootId(e.target.value ? Number(e.target.value) : null)
                        setCategoryId(null)
                        setErrors((er) => ({ ...er, categoryId: undefined }))
                      }}
                      options={(categories.data ?? []).map((c) => ({ value: String(c.id), label: c.name }))}
                    />
                    <Select
                      aria-label="세부 카테고리"
                      invalid={p.invalid && rootId !== null}
                      disabled={!root}
                      placeholder={root ? '세부 카테고리' : '대분류 먼저'}
                      value={categoryId ? String(categoryId) : ''}
                      onChange={(e) => {
                        setCategoryId(e.target.value ? Number(e.target.value) : null)
                        setErrors((er) => ({ ...er, categoryId: undefined }))
                      }}
                      options={(root?.children ?? []).map((c) => ({ value: String(c.id), label: c.name }))}
                    />
                  </div>
                  {categories.data?.length === 0 && <p className="text-sm text-ink-muted">등록된 카테고리가 없어요. 운영자에게 문의해 주세요.</p>}
                  {root && root.children.length === 0 && <p className="text-sm text-ink-muted">이 대분류에는 세부 카테고리가 아직 없어요. 다른 대분류를 골라 주세요.</p>}
                </>
              )}
            </Field>
            <Field label="제목" error={errors.title} hint={`${title.length}/100`} required>
              {(p) => <Input {...p} maxLength={100} placeholder="라이카 M6 필름 카메라 (상태 A)" value={title} onChange={(e) => setTitle(e.target.value)} />}
            </Field>
            <Field label="상품 설명" error={errors.description} hint="상태, 구성품, 사용 기간을 적으면 입찰이 잘 들어와요." required>
              {(p) => <Textarea {...p} placeholder="셔터 정상, 노출계 작동합니다. 렌즈 미포함, 박스 있음." value={description} onChange={(e) => setDescription(e.target.value)} />}
            </Field>
          </Card>

          <Card className="space-y-4 p-5 sm:p-6">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-bold">사진</h2>
              <span className="num text-sm text-ink-muted">
                {images.length}/{MAX_IMAGES}
              </span>
            </div>
            <p className="-mt-2 text-[13px] text-ink-muted">JPG, PNG, WEBP · 장당 5MB까지예요. 첫 번째 사진이 대표 사진이에요.</p>
            <ImageUploader
              images={images}
              onChange={(next) => {
                setImages(next)
                setErrors((e) => ({ ...e, imageUrls: undefined }))
              }}
              onUploadingChange={setUploading}
              error={errors.imageUrls}
            />
          </Card>

          <Card className="space-y-5 p-5 sm:p-6">
            <h2 className="text-base font-bold">가격과 기간</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="시작가" error={errors.startPrice} hint="1,000원 이상, 100원 단위" required>
                {(p) => (
                  <MoneyInput {...p} value={startPrice} onChange={setStartPrice} placeholder="10,000" />
                )}
              </Field>
              <Field label="즉시구매가 (선택)" error={errors.buyNowPrice} hint="이 금액이면 바로 낙찰돼요">
                {(p) => <MoneyInput {...p} value={buyNowPrice} onChange={setBuyNowPrice} placeholder="없음" />}
              </Field>
            </div>
            {!editId && (
              <Field label="경매 기간" error={errors.durationDays} required>
                {(p) => (
                  <div id={p.id} className="flex flex-wrap gap-1.5" role="radiogroup">
                    {DURATIONS.map((d) => (
                      <button
                        key={d}
                        type="button"
                        role="radio"
                        aria-checked={durationDays === d}
                        onClick={() => setDurationDays(d)}
                        className={cn(
                          'h-9 min-w-14 rounded-lg border px-3 text-sm font-medium',
                          durationDays === d ? 'border-accent bg-accent-soft text-accent-ink' : 'border-line-strong text-ink-soft hover:border-ink-muted',
                        )}
                      >
                        {d}일
                      </button>
                    ))}
                  </div>
                )}
              </Field>
            )}
          </Card>
        </div>

        <aside className="lg:sticky lg:top-24 lg:self-start">
          <p className="mb-2 text-[13px] font-medium text-ink-muted">목록에서 이렇게 보여요</p>
          <div className="pointer-events-none max-w-[280px]">
            <AuctionCard
              auction={{
                id: 0,
                title: title || '상품 제목',
                thumbnailUrl: images[0] ?? null,
                categoryName,
                currentPrice: start ?? 0,
                buyNowPrice: buyNow,
                bidCount: 0,
                status: 'ACTIVE',
                endAt: new Date(Date.now() + durationDays * 86400_000 + 9 * 3600_000).toISOString().slice(0, 19),
              }}
            />
          </div>
          {start ? (
            <Card className="mt-4 p-4 text-sm">
              <p className="font-semibold">시작가로 팔리면</p>
              <dl className="num mt-2 space-y-1 text-ink-soft">
                <div className="flex justify-between">
                  <dt>판매가</dt>
                  <dd>{won(start)}</dd>
                </div>
                <div className="flex justify-between">
                  <dt>수수료 ({start <= 99_999 ? '5' : '3'}%)</dt>
                  <dd>-{won(fee)}</dd>
                </div>
                <div className="flex justify-between border-t border-line pt-1.5 font-semibold text-ink">
                  <dt>정산 예정</dt>
                  <dd>{won(start - fee)}</dd>
                </div>
              </dl>
              <p className="mt-2 text-xs text-ink-muted">구매자가 구매확정하면 포인트로 정산돼요.</p>
            </Card>
          ) : null}
          <Button type="submit" variant="primary" size="lg" className="mt-4 w-full" loading={save.isPending} disabled={uploading}>
            {uploading ? '사진 올리는 중…' : editId ? '수정 내용 저장' : '경매 시작하기'}
          </Button>
        </aside>
      </form>
    </div>
  )
}

function MoneyInput({ value, onChange, ...rest }: { value: string; onChange: (v: string) => void; id: string; invalid: boolean; placeholder?: string; 'aria-describedby'?: string }) {
  return (
    <div className="relative">
      <Input
        {...rest}
        inputMode="numeric"
        className="num pr-9"
        value={value}
        onChange={(e) => {
          const v = parseAmount(e.target.value)
          onChange(v === null ? '' : num(v))
        }}
      />
      <span className="pointer-events-none absolute top-1/2 right-3.5 -translate-y-1/2 text-sm text-ink-muted">원</span>
    </div>
  )
}

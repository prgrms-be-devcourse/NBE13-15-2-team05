import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, ImagePlus, X } from 'lucide-react'
import { toast } from 'sonner'
import { FullPageSpinner } from '@/auth/guards'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import { Field, Input, Textarea } from '@/components/ui/input'
import { Card, PageHeader } from '@/components/ui/misc'
import { AuctionCard } from '@/features/auctions/AuctionCard'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { estimateFee, num, parseAmount, won } from '@/lib/format'

const DURATIONS = [1, 3, 5, 7, 14]
type Errors = Partial<Record<'categoryId' | 'title' | 'description' | 'startPrice' | 'buyNowPrice' | 'imageUrls' | 'durationDays', string>>

const SAMPLE_IMAGES = [
  'https://images.unsplash.com/photo-1526170375885-4d8ecf77b99f?w=1200',
  'https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=1200',
]

export function AuctionFormPage() {
  const { id } = useParams()
  const editId = id ? Number(id) : null
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const categories = useQuery({ queryKey: ['categories'], queryFn: endpoints.categories.list, staleTime: 5 * 60_000 })
  const existing = useQuery({ queryKey: ['auction', editId], queryFn: () => endpoints.auctions.get(editId!), enabled: editId !== null })

  const [categoryId, setCategoryId] = useState<number | null>(null)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [startPrice, setStartPrice] = useState('')
  const [buyNowPrice, setBuyNowPrice] = useState('')
  const [durationDays, setDurationDays] = useState(7)
  const [images, setImages] = useState<string[]>([])
  const [imageInput, setImageInput] = useState('')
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

  const start = parseAmount(startPrice)
  const buyNow = parseAmount(buyNowPrice)

  const validate = (): Errors => {
    const e: Errors = {}
    if (!categoryId) e.categoryId = '카테고리를 골라 주세요.'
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
    save.mutate()
  }

  const addImage = () => {
    const url = imageInput.trim()
    if (!url) return
    if (!/^https?:\/\/\S+$/.test(url)) return setErrors((e) => ({ ...e, imageUrls: 'http(s)로 시작하는 이미지 주소를 넣어 주세요.' }))
    if (images.length >= 10) return setErrors((e) => ({ ...e, imageUrls: '사진은 10장까지예요.' }))
    setImages((list) => [...list, url])
    setImageInput('')
    setErrors((e) => ({ ...e, imageUrls: undefined }))
  }

  const move = (i: number, d: -1 | 1) =>
    setImages((list) => {
      const next = [...list]
      ;[next[i], next[i + d]] = [next[i + d], next[i]]
      return next
    })

  if (editId && existing.isPending) return <FullPageSpinner />
  if (editId && existing.data && (!existing.data.mine || existing.data.bidCount > 0 || existing.data.status !== 'ACTIVE')) {
    return <p className="py-20 text-center text-ink-muted">입찰이 있거나 끝난 경매, 남의 경매는 수정할 수 없어요.</p>
  }

  const fee = start ? estimateFee(start) : 0
  const categoryName = categories.data?.find((c) => c.id === categoryId)?.name ?? '카테고리'

  return (
    <div>
      <PageHeader title={editId ? '경매 수정' : '경매 등록'} description={editId ? '입찰이 들어오기 전까지만 바꿀 수 있어요.' : '사진과 가격을 정하면 바로 경매가 시작돼요.'} />
      <form onSubmit={onSubmit} noValidate className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
        <div className="space-y-6">
          <Card className="space-y-5 p-5 sm:p-6">
            <h2 className="text-base font-bold">기본 정보</h2>
            <Field label="카테고리" error={errors.categoryId} required>
              {(p) => (
                <>
                  <Select
                    {...p}
                    required
                    placeholder="카테고리를 골라 주세요"
                    value={categoryId ? String(categoryId) : ''}
                    onChange={(e) => {
                      setCategoryId(e.target.value ? Number(e.target.value) : null)
                      setErrors((er) => ({ ...er, categoryId: undefined }))
                    }}
                    options={(categories.data ?? []).map((c) => ({ value: String(c.id), label: c.name }))}
                  />
                  {categories.data?.length === 0 && <p className="text-sm text-ink-muted">등록된 카테고리가 없어요. 운영자에게 문의해 주세요.</p>}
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
              <span className="num text-sm text-ink-muted">{images.length}/10</span>
            </div>
            <p className="-mt-2 text-[13px] text-ink-muted">이미지 주소(URL)를 붙여 넣어 주세요. 첫 번째 사진이 대표 사진이에요.</p>
            <div className="flex gap-2">
              <Input
                placeholder="https://..."
                value={imageInput}
                onChange={(e) => setImageInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.preventDefault()
                    addImage()
                  }
                }}
                invalid={Boolean(errors.imageUrls)}
                aria-label="이미지 주소"
              />
              <Button onClick={addImage} variant="outline" className="h-11">
                <ImagePlus className="size-4" aria-hidden />
                추가
              </Button>
            </div>
            {errors.imageUrls && (
              <p role="alert" className="text-[13px] text-danger">
                {errors.imageUrls}
              </p>
            )}
            {images.length === 0 ? (
              <button
                type="button"
                onClick={() => setImages(SAMPLE_IMAGES)}
                className="w-full rounded-xl border border-dashed border-line-strong py-8 text-sm text-ink-muted hover:bg-subtle"
              >
                시연용 예시 사진 넣기
              </button>
            ) : (
              <ul className="grid grid-cols-3 gap-3 sm:grid-cols-4">
                {images.map((src, i) => (
                  <li key={src + i} className="group relative overflow-hidden rounded-xl border border-line">
                    <img src={src} alt={`사진 ${i + 1}`} className="aspect-square w-full object-cover" />
                    {i === 0 && <span className="absolute top-1.5 left-1.5 rounded bg-ink/80 px-1.5 py-0.5 text-[10px] font-semibold text-surface">대표</span>}
                    <div className="absolute inset-x-0 bottom-0 flex justify-between bg-gradient-to-t from-black/60 p-1.5 opacity-100 transition-opacity sm:opacity-0 sm:group-hover:opacity-100 sm:group-focus-within:opacity-100">
                      <span className="flex gap-1">
                        <IconBtn label="앞으로" disabled={i === 0} onClick={() => move(i, -1)}>
                          <ArrowUp className="size-3.5 -rotate-90" />
                        </IconBtn>
                        <IconBtn label="뒤로" disabled={i === images.length - 1} onClick={() => move(i, 1)}>
                          <ArrowDown className="size-3.5 -rotate-90" />
                        </IconBtn>
                      </span>
                      <IconBtn label="삭제" onClick={() => setImages((l) => l.filter((_, j) => j !== i))}>
                        <X className="size-3.5" />
                      </IconBtn>
                    </div>
                  </li>
                ))}
              </ul>
            )}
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
          <Button type="submit" variant="primary" size="lg" className="mt-4 w-full" loading={save.isPending}>
            {editId ? '수정 내용 저장' : '경매 시작하기'}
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

function IconBtn({ label, onClick, disabled, children }: { label: string; onClick: () => void; disabled?: boolean; children: React.ReactNode }) {
  return (
    <button type="button" aria-label={label} onClick={onClick} disabled={disabled} className="grid size-6 place-items-center rounded-md bg-white/90 text-ink disabled:opacity-30">
      {children}
    </button>
  )
}

import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { MapPin } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { Field, Input } from '@/components/ui/input'
import { Card, PageHeader, Stat } from '@/components/ui/misc'
import { LinkButton } from '@/components/layout/AppLayout'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { points } from '@/lib/format'
import type { Address, Me } from '@/lib/types'

const PHONE = /^01[016789]-\d{3,4}-\d{4}$/

function formatPhone(input: string) {
  const d = input.replace(/\D/g, '').slice(0, 11)
  if (d.length < 4) return d
  if (d.length < 8) return `${d.slice(0, 3)}-${d.slice(3)}`
  if (d.length === 10) return `${d.slice(0, 3)}-${d.slice(3, 6)}-${d.slice(6)}`
  return `${d.slice(0, 3)}-${d.slice(3, 7)}-${d.slice(7)}`
}

export function MePage() {
  const { me } = useAuth()
  if (!me) return null
  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="내 정보" description={me.email} />
      <div className="mb-6 grid grid-cols-2 gap-3">
        <Stat label="사용 가능 포인트" value={points(me.availableBalance)} />
        <Stat label="입찰·거래로 묶인 포인트" value={points(me.lockedBalance)} />
      </div>
      <div className="space-y-6">
        <ProfileForm me={me} />
        <AddressForm me={me} />
      </div>
    </div>
  )
}

function useUpdateMe(success: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: endpoints.me.update,
    onSuccess: (data) => {
      queryClient.setQueryData(meQueryKey, data)
      toast.success(success)
    },
  })
}

function ProfileForm({ me }: { me: Me }) {
  const [nickname, setNickname] = useState(me.nickname)
  const [phone, setPhone] = useState(me.phone)
  const [errors, setErrors] = useState<{ nickname?: string; phone?: string }>({})
  const update = useUpdateMe('내 정보를 저장했어요')
  const dirty = nickname !== me.nickname || phone !== me.phone

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    const v: typeof errors = {}
    if (nickname.trim().length < 2 || nickname.trim().length > 30) v.nickname = '닉네임은 2자 이상 30자 이하예요.'
    if (!PHONE.test(phone)) v.phone = '010-1234-5678 형식으로 입력해 주세요.'
    setErrors(v)
    if (Object.keys(v).length) return
    update.mutate(
      { nickname: nickname.trim(), phone },
      {
        onError: (err) => {
          if (err instanceof ApiError && err.code === 'NICKNAME_DUPLICATED') setErrors({ nickname: err.message })
          else toast.error(err.message)
        },
      },
    )
  }

  return (
    <Card className="p-5 sm:p-6">
      <h2 className="text-base font-bold">프로필</h2>
      <form onSubmit={onSubmit} className="mt-4 grid gap-4 sm:grid-cols-2" noValidate>
        <Field label="닉네임" error={errors.nickname}>
          {(p) => <Input {...p} value={nickname} onChange={(e) => setNickname(e.target.value)} />}
        </Field>
        <Field label="휴대폰 번호" error={errors.phone} hint="거래 상대방에게만 보여요">
          {(p) => <Input {...p} type="tel" inputMode="numeric" value={phone} onChange={(e) => setPhone(formatPhone(e.target.value))} />}
        </Field>
        <div className="flex justify-end sm:col-span-2">
          <Button type="submit" variant="primary" disabled={!dirty} loading={update.isPending}>
            저장
          </Button>
        </div>
      </form>
    </Card>
  )
}

const emptyAddress: Address = { recipientName: '', recipientPhone: '', zipCode: '', address1: '', address2: '' }

function AddressForm({ me }: { me: Me }) {
  const [params] = useSearchParams()
  const highlight = params.get('setup') === 'address'
  const ref = useRef<HTMLDivElement>(null)
  const [form, setForm] = useState<Address>(me.address ?? { ...emptyAddress, recipientName: me.nickname, recipientPhone: me.phone })
  const [errors, setErrors] = useState<Partial<Record<keyof Address, string>>>({})
  const update = useUpdateMe('배송지를 저장했어요')
  const clear = useUpdateMe('배송지를 지웠어요')

  useEffect(() => {
    if (highlight) ref.current?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }, [highlight])

  const set = (k: keyof Address) => (v: string) => {
    setForm((f) => ({ ...f, [k]: v }))
    setErrors((e) => ({ ...e, [k]: undefined }))
  }

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    const v: typeof errors = {}
    if (!form.recipientName.trim()) v.recipientName = '받는 분 이름을 입력해 주세요.'
    if (!PHONE.test(form.recipientPhone)) v.recipientPhone = '010-1234-5678 형식으로 입력해 주세요.'
    if (!/^\d{5}$/.test(form.zipCode)) v.zipCode = '우편번호 5자리를 입력해 주세요.'
    if (!form.address1.trim()) v.address1 = '주소를 입력해 주세요.'
    setErrors(v)
    if (Object.keys(v).length) return
    update.mutate(
      { address: { ...form, recipientName: form.recipientName.trim(), address1: form.address1.trim(), address2: form.address2?.trim() || null } },
      {
        onError: (err) => {
          if (err instanceof ApiError && err.fieldErrors.length) {
            setErrors(Object.fromEntries(err.fieldErrors.map((f) => [f.field.replace('address.', ''), f.reason])))
          } else toast.error(err.message)
        },
      },
    )
  }

  return (
    <div ref={ref}>
      <Card className={cn('p-5 transition-shadow sm:p-6', highlight && !me.address && 'ring-2 ring-accent')}>
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="flex items-center gap-1.5 text-base font-bold">
              <MapPin className="size-4 text-accent" aria-hidden />
              기본 배송지
            </h2>
            <p className="mt-1 text-[13px] text-ink-muted">
              {me.address ? '낙찰되면 이 주소가 거래에 복사돼요.' : '배송지를 등록해야 입찰할 수 있어요.'}
            </p>
          </div>
          {me.address && (
            <Button
              variant="ghost"
              size="sm"
              loading={clear.isPending}
              onClick={() =>
                clear.mutate(
                  { clearAddress: true },
                  {
                    onSuccess: () => setForm({ ...emptyAddress }),
                    onError: (err) => toast.error(err.message),
                  },
                )
              }
            >
              지우기
            </Button>
          )}
        </div>
        <form onSubmit={onSubmit} className="mt-4 grid gap-4 sm:grid-cols-2" noValidate>
          <Field label="받는 분" error={errors.recipientName} required>
            {(p) => <Input {...p} autoComplete="name" value={form.recipientName} onChange={(e) => set('recipientName')(e.target.value)} />}
          </Field>
          <Field label="연락처" error={errors.recipientPhone} required>
            {(p) => <Input {...p} type="tel" inputMode="numeric" value={form.recipientPhone} onChange={(e) => set('recipientPhone')(formatPhone(e.target.value))} />}
          </Field>
          <Field label="우편번호" error={errors.zipCode} required>
            {(p) => <Input {...p} inputMode="numeric" maxLength={5} autoComplete="postal-code" placeholder="06236" value={form.zipCode} onChange={(e) => set('zipCode')(e.target.value.replace(/\D/g, ''))} />}
          </Field>
          <div className="hidden sm:block" />
          <Field label="주소" error={errors.address1} className="sm:col-span-2" required>
            {(p) => <Input {...p} autoComplete="address-line1" placeholder="서울특별시 강남구 테헤란로 123" value={form.address1} onChange={(e) => set('address1')(e.target.value)} />}
          </Field>
          <Field label="상세 주소" className="sm:col-span-2">
            {(p) => <Input {...p} autoComplete="address-line2" placeholder="4층 401호" value={form.address2 ?? ''} onChange={(e) => set('address2')(e.target.value)} />}
          </Field>
          <div className="flex items-center justify-end gap-2 sm:col-span-2">
            {highlight && me.address && (
              <LinkButton to="/" variant="ghost" size="md">
                경매 둘러보기
              </LinkButton>
            )}
            <Button type="submit" variant="primary" loading={update.isPending}>
              배송지 저장
            </Button>
          </div>
        </form>
      </Card>
    </div>
  )
}

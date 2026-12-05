import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { useAuth } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { Field, Input } from '@/components/ui/input'
import { availabilityHint, useAvailability } from '@/hooks/useAvailability'
import { ApiError } from '@/lib/api'
import { endpoints } from '@/lib/endpoints'
import { AuthShell } from './AuthShell'

type Form = { email: string; password: string; passwordConfirm: string; nickname: string; phone: string }
type Errors = Partial<Record<keyof Form, string>>

const PHONE = /^01[016789]-\d{3,4}-\d{4}$/
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** 숫자만 입력해도 010-1234-5678 모양으로 맞춘다 */
function formatPhone(input: string) {
  const d = input.replace(/\D/g, '').slice(0, 11)
  if (d.length < 4) return d
  if (d.length < 8) return `${d.slice(0, 3)}-${d.slice(3)}`
  if (d.length === 10) return `${d.slice(0, 3)}-${d.slice(3, 6)}-${d.slice(6)}`
  return `${d.slice(0, 3)}-${d.slice(3, 7)}-${d.slice(7)}`
}

function validate(f: Form): Errors {
  const e: Errors = {}
  if (!EMAIL.test(f.email)) e.email = '이메일 형식을 확인해 주세요.'
  if (f.password.length < 8 || f.password.length > 64) e.password = '비밀번호는 8자 이상 64자 이하예요.'
  if (f.passwordConfirm !== f.password) e.passwordConfirm = '비밀번호가 서로 달라요.'
  if (f.nickname.trim().length < 2 || f.nickname.trim().length > 30) e.nickname = '닉네임은 2자 이상 30자 이하예요.'
  if (!PHONE.test(f.phone)) e.phone = '010-1234-5678 형식으로 입력해 주세요.'
  return e
}

export function SignupPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const [form, setForm] = useState<Form>({ email: '', password: '', passwordConfirm: '', nickname: '', phone: '' })
  const [errors, setErrors] = useState<Errors>({})
  const [loading, setLoading] = useState(false)
  const nick = form.nickname.trim()
  const emailState = useAvailability('email', form.email, { valid: EMAIL.test(form.email.trim()) })
  const nicknameState = useAvailability('nickname', form.nickname, { valid: nick.length >= 2 && nick.length <= 30 })
  const takenEmail = emailState === 'taken' ? '이미 가입한 이메일이에요. 로그인해 보세요.' : undefined
  const takenNickname = nicknameState === 'taken' ? '이미 쓰는 닉네임이에요. 다른 이름을 골라 주세요.' : undefined

  const set = (key: keyof Form) => (value: string) => {
    setForm((f) => ({ ...f, [key]: value }))
    if (errors[key]) setErrors((e) => ({ ...e, [key]: undefined }))
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const v = validate(form)
    setErrors(v)
    if (Object.keys(v).length || takenEmail || takenNickname) return

    setLoading(true)
    try {
      await endpoints.auth.signup({ email: form.email.trim(), password: form.password, nickname: form.nickname.trim(), phone: form.phone })
      await login(form.email.trim(), form.password)
      toast.success('가입을 환영해요. 배송지를 등록하면 바로 입찰할 수 있어요')
      navigate('/me?setup=address', { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.code === 'EMAIL_DUPLICATED') setErrors({ email: err.message })
        else if (err.code === 'NICKNAME_DUPLICATED') setErrors({ nickname: err.message })
        else if (err.fieldErrors.length) {
          setErrors(Object.fromEntries(err.fieldErrors.map((f) => [f.field, f.reason])) as Errors)
        } else toast.error(err.message)
      }
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthShell
      title="경매장에 오신 걸 환영해요"
      description="가입하고 가상 포인트로 경매를 시작하세요"
      footer={
        <>
          이미 계정이 있나요?{' '}
          <Link to="/login" className="font-semibold text-accent hover:underline">
            로그인
          </Link>
        </>
      }
    >
      <form onSubmit={onSubmit} className="flex flex-col gap-4" noValidate>
        <Field label="이메일" error={errors.email ?? takenEmail} hint={availabilityHint(emailState, '이메일')} required>
          {(p) => <Input {...p} type="email" autoComplete="email" placeholder="name@example.com" value={form.email} onChange={(e) => set('email')(e.target.value)} autoFocus />}
        </Field>
        <Field label="비밀번호" error={errors.password} hint="8자 이상" required>
          {(p) => <Input {...p} type="password" autoComplete="new-password" value={form.password} onChange={(e) => set('password')(e.target.value)} />}
        </Field>
        <Field label="비밀번호 확인" error={errors.passwordConfirm} required>
          {(p) => <Input {...p} type="password" autoComplete="new-password" value={form.passwordConfirm} onChange={(e) => set('passwordConfirm')(e.target.value)} />}
        </Field>
        <Field label="닉네임" error={errors.nickname ?? takenNickname} hint={availabilityHint(nicknameState, '닉네임') ?? '다른 사람에게 보이는 이름이에요'} required>
          {(p) => <Input {...p} autoComplete="nickname" placeholder="빈티지상회" value={form.nickname} onChange={(e) => set('nickname')(e.target.value)} />}
        </Field>
        <Field label="휴대폰 번호" error={errors.phone} hint="거래가 성립하면 상대방에게만 보여요" required>
          {(p) => (
            <Input {...p} type="tel" inputMode="numeric" autoComplete="tel" placeholder="010-1234-5678" value={form.phone} onChange={(e) => set('phone')(formatPhone(e.target.value))} />
          )}
        </Field>
        <Button type="submit" variant="primary" size="lg" loading={loading} className="mt-2 w-full">
          가입하기
        </Button>
      </form>
    </AuthShell>
  )
}

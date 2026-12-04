import { useEffect, useId, useRef, useState, type DragEvent } from 'react'
import { ArrowDown, ArrowUp, ImagePlus, Loader2, X } from 'lucide-react'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'

/** 백엔드 검사(R-81)와 같은 조건. 올리기 전에 막아서 기다렸다 실패하는 일을 없앤다 */
const ACCEPT = ['image/jpeg', 'image/png', 'image/webp']
const MAX_BYTES = 5 * 1024 * 1024
export const MAX_IMAGES = 10

type Pending = { key: string; preview: string; name: string }

type Props = {
  images: string[]
  onChange: (next: string[] | ((prev: string[]) => string[])) => void
  onUploadingChange?: (uploading: boolean) => void
  error?: string
}

/**
 * 경매 사진 올리기. 파일을 고르거나 끌어다 놓으면 하나씩 서버에 올리고 받은 URL을 목록에 붙인다.
 * 첫 번째 사진이 대표 사진이고, 순서를 바꾸거나 뺄 수 있다
 */
export function ImageUploader({ images, onChange, onUploadingChange, error }: Props) {
  const inputId = useId()
  const inputRef = useRef<HTMLInputElement>(null)
  const [pending, setPending] = useState<Pending[]>([])
  const [problems, setProblems] = useState<string[]>([])
  const [dragging, setDragging] = useState(false)

  useEffect(() => onUploadingChange?.(pending.length > 0), [pending.length, onUploadingChange])

  const addFiles = (files: File[]) => {
    const room = MAX_IMAGES - images.length - pending.length
    const issues: string[] = []
    const accepted: File[] = []
    for (const f of files) {
      if (!ACCEPT.includes(f.type)) issues.push(`${f.name}: JPG, PNG, WEBP만 올릴 수 있어요`)
      else if (f.size > MAX_BYTES) issues.push(`${f.name}: 5MB 이하만 올릴 수 있어요`)
      else if (accepted.length >= room) issues.push(`사진은 ${MAX_IMAGES}장까지예요. ${f.name}은 빠졌어요`)
      else accepted.push(f)
    }
    setProblems(issues)
    accepted.forEach(upload)
  }

  const upload = async (file: File) => {
    const item: Pending = { key: `${file.name}-${crypto.randomUUID()}`, preview: URL.createObjectURL(file), name: file.name }
    setPending((list) => [...list, item])
    try {
      const { url } = await endpoints.images.upload(file)
      onChange((prev) => [...prev, url])
    } catch (e) {
      const message = e instanceof ApiError ? e.message : '사진을 올리지 못했어요'
      setProblems((p) => [...p, `${file.name}: ${message}`])
    } finally {
      URL.revokeObjectURL(item.preview)
      setPending((list) => list.filter((p) => p.key !== item.key))
    }
  }

  const onDrop = (e: DragEvent) => {
    e.preventDefault()
    setDragging(false)
    addFiles(Array.from(e.dataTransfer.files))
  }

  const move = (i: number, d: -1 | 1) =>
    onChange((list) => {
      const next = [...list]
      ;[next[i], next[i + d]] = [next[i + d], next[i]]
      return next
    })

  const full = images.length + pending.length >= MAX_IMAGES
  const messages = [...(error ? [error] : []), ...problems]

  return (
    <div>
      <input
        ref={inputRef}
        id={inputId}
        type="file"
        accept={ACCEPT.join(',')}
        multiple
        className="sr-only"
        onChange={(e) => {
          addFiles(Array.from(e.target.files ?? []))
          e.target.value = ''
        }}
      />

      <ul className="grid grid-cols-3 gap-3 sm:grid-cols-4">
        {images.map((src, i) => (
          <li key={src} className="group relative overflow-hidden rounded-xl border border-line">
            <img src={src} alt={`사진 ${i + 1}`} className="aspect-square w-full bg-subtle object-cover" />
            {i === 0 && <span className="absolute top-1.5 left-1.5 rounded bg-ink/80 px-1.5 py-0.5 text-[10px] font-semibold text-surface">대표</span>}
            <div className="absolute inset-x-0 bottom-0 flex justify-between bg-gradient-to-t from-black/60 p-1.5 opacity-100 transition-opacity sm:opacity-0 sm:group-hover:opacity-100 sm:group-focus-within:opacity-100">
              <span className="flex gap-1">
                <IconBtn label={`사진 ${i + 1} 앞으로`} disabled={i === 0} onClick={() => move(i, -1)}>
                  <ArrowUp className="size-3.5 -rotate-90" />
                </IconBtn>
                <IconBtn label={`사진 ${i + 1} 뒤로`} disabled={i === images.length - 1} onClick={() => move(i, 1)}>
                  <ArrowDown className="size-3.5 -rotate-90" />
                </IconBtn>
              </span>
              <IconBtn label={`사진 ${i + 1} 빼기`} onClick={() => onChange((l) => l.filter((u) => u !== src))}>
                <X className="size-3.5" />
              </IconBtn>
            </div>
          </li>
        ))}
        {pending.map((p) => (
          <li key={p.key} className="relative overflow-hidden rounded-xl border border-line">
            <img src={p.preview} alt="" className="aspect-square w-full object-cover opacity-50" />
            <span className="absolute inset-0 grid place-items-center">
              <Loader2 className="size-6 animate-spin text-ink" aria-label={`${p.name} 올리는 중`} />
            </span>
          </li>
        ))}
        {!full && (
          <li>
            <label
              htmlFor={inputId}
              onDragOver={(e) => {
                e.preventDefault()
                setDragging(true)
              }}
              onDragLeave={() => setDragging(false)}
              onDrop={onDrop}
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault()
                  inputRef.current?.click()
                }
              }}
              className={cn(
                'flex aspect-square cursor-pointer flex-col items-center justify-center gap-1.5 rounded-xl border border-dashed text-center text-xs text-ink-muted transition-colors hover:bg-subtle focus-visible:ring-3 focus-visible:ring-accent/30 focus-visible:outline-none',
                dragging ? 'border-accent bg-accent-soft text-accent-ink' : error ? 'border-danger' : 'border-line-strong',
              )}
            >
              <ImagePlus className="size-6" aria-hidden />
              <span className="font-medium">{images.length === 0 ? '사진 올리기' : '사진 추가'}</span>
              <span className="hidden sm:block">끌어다 놓아도 돼요</span>
            </label>
          </li>
        )}
      </ul>

      {messages.length > 0 && (
        <ul role="alert" className="mt-3 space-y-0.5 text-[13px] text-danger">
          {messages.map((m) => (
            <li key={m}>{m}</li>
          ))}
        </ul>
      )}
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

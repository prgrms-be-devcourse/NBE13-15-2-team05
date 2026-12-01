import { forwardRef, type SelectHTMLAttributes } from 'react'
import { ChevronDown } from 'lucide-react'
import { cn } from '@/lib/cn'

type Option = { value: string; label: string }

/** 드롭다운. 접근성과 모바일 휠 선택을 위해 네이티브 select를 감싼다 */
export const Select = forwardRef<
  HTMLSelectElement,
  Omit<SelectHTMLAttributes<HTMLSelectElement>, 'children' | 'size'> & { options: Option[]; placeholder?: string; invalid?: boolean; size?: 'sm' | 'md' }
>(function Select({ options, placeholder, invalid, size = 'md', className, ...rest }, ref) {
  return (
    <div className={cn('relative', className)}>
      <select
        ref={ref}
        aria-invalid={invalid || undefined}
        className={cn(
          'w-full cursor-pointer appearance-none rounded-[10px] border bg-surface pr-9 pl-3.5 text-ink transition-colors outline-none focus:border-accent focus:ring-3 focus:ring-accent/15',
          size === 'sm' ? 'h-9 text-[13px] font-medium' : 'h-11 text-[15px]',
          invalid ? 'border-danger' : 'border-line-strong hover:border-ink-muted',
        )}
        {...rest}
      >
        {placeholder !== undefined && (
          <option value="" disabled={rest.required}>
            {placeholder}
          </option>
        )}
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
      <ChevronDown className="pointer-events-none absolute top-1/2 right-3 size-4 -translate-y-1/2 text-ink-muted" aria-hidden />
    </div>
  )
})

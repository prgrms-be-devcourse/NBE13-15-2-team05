import type { ReactNode } from 'react'
import { Gavel } from 'lucide-react'

export function AuthShell({ title, description, children, footer }: { title: string; description: string; children: ReactNode; footer: ReactNode }) {
  return (
    <div className="mx-auto flex w-full max-w-[420px] flex-col py-6 sm:py-12">
      <div className="mb-8 flex flex-col items-center text-center">
        <span className="mb-4 grid size-12 place-items-center rounded-2xl bg-accent text-white">
          <Gavel className="size-6" aria-hidden />
        </span>
        <h1 className="text-2xl font-bold tracking-tight">{title}</h1>
        <p className="mt-1.5 text-sm text-ink-muted">{description}</p>
      </div>
      <div className="rounded-card border border-line bg-surface p-6 sm:p-8">{children}</div>
      <div className="mt-6 text-center text-sm text-ink-muted">{footer}</div>
    </div>
  )
}

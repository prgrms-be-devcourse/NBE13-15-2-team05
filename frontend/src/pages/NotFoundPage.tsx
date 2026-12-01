import { Compass } from 'lucide-react'
import { LinkButton } from '@/components/layout/AppLayout'
import { EmptyState } from '@/components/ui/misc'

export function NotFoundPage() {
  return (
    <EmptyState
      className="py-24"
      icon={<Compass className="size-6" />}
      title="페이지를 찾을 수 없어요"
      description="주소가 바뀌었거나 없어진 페이지예요."
      action={
        <LinkButton to="/" variant="primary" size="md">
          경매 둘러보기
        </LinkButton>
      }
    />
  )
}

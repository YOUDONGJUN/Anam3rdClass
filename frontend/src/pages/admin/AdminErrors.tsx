import { useState } from 'react'
import { Check, CircleCheck, Globe, Server, Smartphone } from 'lucide-react'
import { useAdminErrors, useResolveError } from '../../api/queries'
import type { ErrorLogItem, ErrorSource } from '../../api/types'
import { Button, EmptyState, ErrorState, Segmented, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'
import { useToast } from '../../components/toastContext'
import { useConfirm } from '../../components/confirmContext'
import { formatDateTime, formatRelative } from '../../lib/time'
import { BackupCard } from './AdminBackups'

const SOURCE: Record<ErrorSource, { label: string; Icon: typeof Server }> = {
  SERVER: { label: '서버', Icon: Server },
  WEB: { label: '웹', Icon: Globe },
  APP: { label: '앱', Icon: Smartphone },
}

function ErrorRow({ e }: { e: ErrorLogItem }) {
  const resolve = useResolveError()
  const toast = useToast()
  const { label, Icon } = SOURCE[e.source]
  return (
    <li className={`flex min-w-0 flex-col gap-2 px-5 py-4 ${e.resolved ? 'opacity-60' : ''}`}>
      <div className="flex flex-wrap items-center gap-2 text-[13px] font-semibold text-ink-3">
        <span className="inline-flex items-center gap-1 rounded-md bg-surface-2 px-2 py-0.5 text-ink-2">
          <Icon className="size-3.5" aria-hidden />
          {label}
        </span>
        <span className="tabular-nums">{e.hits.toLocaleString()}번</span>
        <span aria-hidden>·</span>
        <time dateTime={e.lastSeenAt} title={formatDateTime(e.lastSeenAt)}>
          {formatRelative(e.lastSeenAt)}
        </time>
        {e.resolved && (
          <span className="inline-flex items-center gap-1 text-ok-ink">
            <CircleCheck className="size-3.5" aria-hidden />
            해결
          </span>
        )}
      </div>
      <p className="text-[15px] leading-snug font-semibold [overflow-wrap:anywhere] text-ink">{e.message}</p>
      {e.path && <p className="text-[13px] [overflow-wrap:anywhere] text-ink-3">{e.path}</p>}
      {(e.detail || e.userAgent) && (
        <details className="min-w-0 text-[13px] text-ink-2">
          <summary className="hit cursor-pointer font-semibold text-ink-3">자세히</summary>
          {e.detail && (
            <pre className="mt-2 max-h-72 max-w-full overflow-auto rounded-lg bg-surface-2 p-3 font-mono text-[12px] leading-relaxed whitespace-pre-wrap [overflow-wrap:anywhere]">
              {e.detail}
            </pre>
          )}
          {e.userAgent && <p className="mt-2 [overflow-wrap:anywhere] text-ink-3">{e.userAgent}</p>}
          <p className="mt-1 text-ink-3">처음 {formatDateTime(e.firstSeenAt)}</p>
        </details>
      )}
      {!e.resolved && (
        <div>
          <Button
            variant="secondary"
            size="sm"
            disabled={resolve.isPending}
            onClick={() => resolve.mutate(e.id, { onError: (err) => toast.show(err.message, 'error') })}
          >
            <Check className="size-4" aria-hidden />
            해결
          </Button>
        </div>
      )}
    </li>
  )
}

/** 운영 오류 기록 (대학원장): 서버에서 처리하지 못한 오류와 원우 화면에서 난 오류. 같은 오류는 한 줄로 모인다 */
export function Errors() {
  const errors = useAdminErrors()
  const resolveAll = useResolveError()
  const toast = useToast()
  const confirm = useConfirm()
  const [show, setShow] = useState<'open' | 'all'>('open')
  if (errors.isPending) return <Spinner />
  if (errors.isError) return <ErrorState message={errors.error.message} onRetry={() => void errors.refetch()} />
  const items = show === 'open' ? errors.data.items.filter((e) => !e.resolved) : errors.data.items
  return (
    <div className="flex flex-col gap-4">
      <BackupCard />
      <h2 className="mt-2 text-[19px] font-extrabold tracking-[-0.02em] text-ink">오류 기록</h2>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Segmented
          label="오류 보기"
          value={show}
          onChange={setShow}
          options={[
            { value: 'open', label: errors.data.open > 0 ? `해결 안 됨 ${errors.data.open}` : '해결 안 됨' },
            { value: 'all', label: '모두' },
          ]}
        />
        {errors.data.open > 0 && (
          <Button
            variant="secondary"
            size="sm"
            disabled={resolveAll.isPending}
            onClick={async () => {
              if (!(await confirm(`오류 ${errors.data.open}개를 모두 해결로 표시할까요?\n\n• 다시 나면 다시 보여요`))) return
              resolveAll.mutate(null, { onError: (err) => toast.show(err.message, 'error') })
            }}
          >
            모두 해결
          </Button>
        )}
      </div>
      <p className="text-[13px] leading-snug text-ink-3">
        서버가 처리하지 못한 오류와 원우 화면에서 난 오류를 모아요. 같은 오류는 한 줄로 모여 횟수만 늘어요. 글 내용 ·
        이메일 · 토큰은 담지 않아요.
      </p>
      {items.length === 0 ? (
        <EmptyState title={show === 'open' ? '해결 안 된 오류가 없어요' : '아직 오류가 없어요'} />
      ) : (
        <ul className={`${cardClass} divide-y divide-line overflow-hidden`}>
          {items.map((e) => (
            <ErrorRow key={e.id} e={e} />
          ))}
        </ul>
      )}
    </div>
  )
}

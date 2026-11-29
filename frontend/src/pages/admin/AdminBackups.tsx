import { DatabaseBackup, Download, TriangleAlert } from 'lucide-react'
import { absoluteUrl } from '../../api/client'
import { useAdminBackups, useBackupNow } from '../../api/queries'
import { Button, ErrorState, Spinner } from '../../components/ui'
import { cardClass } from '../../components/styles'
import { useToast } from '../../components/toastContext'
import { formatDateTime, formatRelative } from '../../lib/time'
import { useNow } from '../../lib/hooks'

function size(bytes: number) {
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))}KB`
  return `${(bytes / 1024 / 1024).toFixed(1)}MB`
}

/** DB 백업 (대학원장): 매일 새벽 5시에 저절로, 14일 동안 둔다. 지금 백업 · 내려받기 */
export function BackupCard() {
  const backups = useAdminBackups()
  const now = useBackupNow()
  const toast = useToast()
  const nowAt = useNow()
  if (backups.isPending) return <Spinner />
  if (backups.isError) return <ErrorState message={backups.error.message} onRetry={() => void backups.refetch()} />
  const d = backups.data
  const stale = !d.lastAt || nowAt.getTime() - new Date(d.lastAt).getTime() > 2 * 24 * 60 * 60_000
  return (
    <section className={`${cardClass} flex min-w-0 flex-col gap-3 px-5 py-5`} aria-labelledby="backup-title">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 id="backup-title" className="flex items-center gap-2 text-[17px] font-extrabold text-ink">
            <DatabaseBackup className="size-5 text-ink-3" aria-hidden />
            DB 백업
          </h2>
          <p className="mt-0.5 text-[13px] leading-snug text-ink-3">
            매일 새벽 5시에 모든 표를 떠서 사진 저장소에 14일 동안 둬요.
            {d.lastAt ? ` 마지막 백업 ${formatRelative(d.lastAt, nowAt)}.` : ' 아직 백업이 없어요.'}
          </p>
        </div>
        <Button
          variant="secondary"
          size="sm"
          loading={now.isPending}
          disabled={now.isPending}
          onClick={() =>
            now.mutate(undefined, {
              onSuccess: () => toast.show('백업했어요'),
              onError: (e) => toast.show(e.message, 'error'),
            })
          }
        >
          지금 백업
        </Button>
      </div>
      {!d.durable && (
        <p className="flex items-start gap-2 rounded-xl bg-danger-soft px-3.5 py-3 text-[13px] leading-snug text-danger-ink">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
          <span>사진 저장소가 R2 가 아니라 서버 폴더예요. 다시 배포하면 백업이 사라져요 (R2_* 환경변수를 넣어 주세요).</span>
        </p>
      )}
      {d.durable && stale && d.lastAt && (
        <p className="flex items-start gap-2 rounded-xl bg-danger-soft px-3.5 py-3 text-[13px] leading-snug text-danger-ink">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
          <span>이틀 넘게 백업이 없어요. 오류 기록을 확인해 주세요.</span>
        </p>
      )}
      {d.items.length > 0 && (
        <ul className="divide-y divide-line">
          {d.items.slice(0, 7).map((b) => (
            <li key={b.id} className="flex min-w-0 items-center justify-between gap-3 py-2.5">
              <span className="min-w-0">
                <span className="block truncate text-[14px] font-semibold text-ink">{formatDateTime(b.createdAt)}</span>
                <span className="tabular block text-[12px] text-ink-3">
                  {size(b.sizeBytes)} · 표 {b.tableCount}개 · {b.rowCount.toLocaleString()}줄
                </span>
              </span>
              <a
                href={absoluteUrl(b.downloadUrl)}
                download
                className="hit inline-flex shrink-0 items-center gap-1 text-[13px] font-semibold text-accent-ink underline underline-offset-2"
              >
                <Download className="size-4" aria-hidden />
                내려받기
              </a>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

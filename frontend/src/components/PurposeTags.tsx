/** 모임 목적 태그 (친목, 학업 …). max 를 주면 그만큼만 보이고 나머지는 "+2" (목록 카드가 칩으로 꽉 차지 않게) */
export function PurposeTags({
  purposes,
  tone = 'surface',
  max,
}: {
  purposes: readonly string[]
  tone?: 'surface' | 'board'
  max?: number
}) {
  const tag = tone === 'board' ? 'bg-board-line text-on-board' : 'bg-surface-2 text-ink-2'
  const shown = max === undefined ? purposes : purposes.slice(0, max)
  const rest = purposes.length - shown.length
  return (
    <ul className="flex flex-wrap gap-1" aria-label="모임 목적">
      {shown.map((p) => (
        <li key={p} className={`rounded-md px-1.5 py-0.5 text-xs font-semibold ${tag}`}>
          {p}
        </li>
      ))}
      {rest > 0 && (
        <li className={`rounded-md px-1.5 py-0.5 text-xs font-semibold ${tag}`} title={purposes.slice(shown.length).join(', ')}>
          <span aria-hidden>+{rest}</span>
          <span className="sr-only">{purposes.slice(shown.length).join(', ')}</span>
        </li>
      )}
    </ul>
  )
}

/**
 * 역 출발 안내판처럼 한 글자씩 접힌 판에 시각을 보여준다: [1][9]:[3][0]
 * 모양은 index.css 의 .flap
 */
export function DepartureBoard({ time, label, size = 'md' }: { time: string; label?: string; size?: 'sm' | 'md' }) {
  const small = size === 'sm'
  return (
    <span role="img" aria-label={label ?? `${time} 출발`} className={`inline-flex items-center pb-[3px] ${small ? 'gap-0.5' : 'gap-1'}`}>
      {time.split('').map((ch, i) =>
        ch === ':' ? (
          <span key={i} aria-hidden className={`px-px font-extrabold text-ink-3 ${small ? 'text-lg' : 'text-2xl'}`}>
            :
          </span>
        ) : (
          <span
            key={i}
            aria-hidden
            className={`flap tabular relative flex items-center justify-center leading-none font-extrabold text-white ${
              small ? 'h-8 w-[23px] rounded-md text-[20px]' : 'h-11 w-[33px] rounded-lg text-[29px]'
            }`}
          >
            {ch}
          </span>
        ),
      )}
    </span>
  )
}

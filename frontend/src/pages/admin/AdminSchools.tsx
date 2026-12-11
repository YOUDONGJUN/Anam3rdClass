import { useState, type FormEvent } from 'react'
import { ChevronDown, Eye, EyeOff, Pencil, X } from 'lucide-react'
import { useAdminSchools, useSchoolAdmin } from '../../api/queries'
import type { Department, School } from '../../api/types'
import { SchoolBadge } from '../../components/SchoolBadge'
import { Button, ErrorState, Field, FormError, Spinner } from '../../components/ui'
import { PlacePicker } from '../../components/PlacePicker'
import { MAP_PROVIDERS } from '../../lib/map'
import type { PlaceValue } from '../../lib/places'
import { cardClass, inputClass } from '../../components/styles'
import { useToast } from '../../components/toastContext'
import { useConfirm } from '../../components/confirmContext'
import { serviceName } from '../../lib/credit'
import { useIsOwner, PLACEHOLDER_COHORT } from './common'

// ---------------- 학교 · 학과 (바꾸기는 대학원장만) ----------------

function SchoolInfoForm({ school }: { school: School }) {
  const { updateSchool } = useSchoolAdmin()
  const toast = useToast()
  const [name, setName] = useState(school.name)
  const [shortName, setShortName] = useState(school.shortName)
  const [graduateSchool, setGraduateSchool] = useState(school.graduateSchool ?? '')
  const [latestCohort, setLatestCohort] = useState(String(school.latestCohort))
  const [place, setPlace] = useState(school.place ?? '')
  // 캠퍼스 위치: 장소 검색으로 학교(정문 등)를 고르면 그 위치. 안 고르면 그대로 둔다
  const [campus, setCampus] = useState<PlaceValue>({ place: '', location: null, region: null })
  const campusChanged =
    campus.location !== null &&
    (campus.location.lat !== school.campus?.lat || campus.location.lng !== school.campus?.lng)
  const changed =
    name !== school.name ||
    shortName !== school.shortName ||
    graduateSchool !== (school.graduateSchool ?? '') ||
    Number(latestCohort) !== school.latestCohort ||
    place.trim() !== (school.place ?? '') ||
    campusChanged

  return (
    <form
      noValidate
      className="grid gap-3 sm:grid-cols-2"
      onSubmit={(e) => {
        e.preventDefault()
        updateSchool.mutate(
          {
            id: school.id,
            name: name.trim(),
            shortName: shortName.trim(),
            graduateSchool: graduateSchool.trim(),
            latestCohort: Number(latestCohort),
            place: place.trim(),
            ...(campusChanged ? { campus: campus.location } : {}),
          },
          {
            onSuccess: () => {
              setCampus({ place: '', location: null, region: null })
              toast.show('학교 정보를 바꿨어요', 'ok')
            },
            onError: (err) => toast.show(err.message, 'error'),
          },
        )
      }}
    >
      <Field label="학교 이름">
        {({ id }) => <input id={id} className={inputClass} value={name} onChange={(e) => setName(e.target.value)} />}
      </Field>
      <Field label="짧은 이름 (배지)">
        {({ id }) => (
          <input id={id} className={inputClass} maxLength={10} value={shortName} onChange={(e) => setShortName(e.target.value)} />
        )}
      </Field>
      <Field label="대학원 이름" optional>
        {({ id }) => (
          <input
            id={id}
            className={inputClass}
            maxLength={40}
            placeholder="예: SW·AI융합대학원"
            value={graduateSchool}
            onChange={(e) => setGraduateSchool(e.target.value)}
          />
        )}
      </Field>
      <Field label="최신 기수" hint="가입 때 1기 ~ 이 기수 중에 골라요">
        {({ id, describedBy }) => (
          <div className="relative">
            <input
              id={id}
              type="number"
              inputMode="numeric"
              min={1}
              max={999}
              aria-describedby={describedBy}
              className={`${inputClass} tabular pr-10 font-semibold`}
              value={latestCohort}
              onChange={(e) => setLatestCohort(e.target.value)}
            />
            <span className="pointer-events-none absolute top-1/2 right-4 -translate-y-1/2 text-ink-3">기</span>
          </div>
        )}
      </Field>
      <Field label="동네 이름 (화면 이름)" optional hint={`이 학교 원우에게 ‘${serviceName({ place })}’로 보여요. 비우면 공식 이름`}>
        {({ id, describedBy }) => (
          <input
            id={id}
            className={inputClass}
            maxLength={6}
            placeholder="예: 신촌"
            aria-describedby={describedBy}
            value={place}
            onChange={(e) => setPlace(e.target.value)}
          />
        )}
      </Field>
      <div className="sm:col-span-2">
        <Field
          label="캠퍼스 위치"
          optional
          hint={school.campus ? '정문 등을 찾아 고르면 바뀌어요' : '정문 등을 찾아 고르세요'}
        >
          {({ id, describedBy }) => (
            <div className="flex flex-col gap-2">
              <PlacePicker id={id} describedBy={describedBy} placeholder="예: 연세대학교 정문" value={campus} onChange={setCampus} />
              {school.campus && !campusChanged && (
                <a
                  href={MAP_PROVIDERS[0].url(school.name, school.campus)}
                  target="_blank"
                  rel="noreferrer"
                  className="hit self-start text-[13px] font-semibold text-ink-2 underline underline-offset-2 hover:text-ink"
                >
                  지금 위치를 카카오맵에서 보기
                </a>
              )}
            </div>
          )}
        </Field>
      </div>
      <div className="sm:col-span-2">
        <Button type="submit" variant="secondary" size="sm" loading={updateSchool.isPending} disabled={!changed || !name.trim() || !shortName.trim() || !latestCohort}>
          저장
        </Button>
      </div>
    </form>
  )
}

function DomainList({ school, editable }: { school: School; editable: boolean }) {
  const { addDomain, removeDomain } = useSchoolAdmin()
  const toast = useToast()
  const confirm = useConfirm()
  const [domain, setDomain] = useState('')
  return (
    <div className="flex flex-col gap-2">
      <h4 className="text-sm font-bold text-ink-2">이메일 도메인</h4>
      <ul className="flex flex-wrap gap-2">
        {school.emailDomains.map((d) => (
          <li key={d.id} className="inline-flex h-9 items-center gap-1 rounded-lg border border-line-strong pr-1 pl-3 text-sm text-ink">
            <span className="tabular">@{d.domain}</span>
            {editable && school.emailDomains.length > 1 && (
              <button
                type="button"
                aria-label={`@${d.domain} 빼기`}
                onClick={async () => {
                  if (!(await confirm(`@${d.domain} 을 뺄까요?\n\n• 이 도메인으로는 새로 인증할 수 없어요`))) return
                  removeDomain.mutate(
                    { schoolId: school.id, domainId: d.id },
                    { onSuccess: () => toast.show('도메인을 뺐어요', 'ok'), onError: (e) => toast.show(e.message, 'error') },
                  )
                }}
                className="flex size-7 items-center justify-center rounded-md text-ink-3 hover:bg-surface-2 hover:text-danger-ink"
              >
                <X className="size-4" aria-hidden />
              </button>
            )}
          </li>
        ))}
      </ul>
      <p className="text-[13px] text-ink-3">하위 도메인도 포함돼요 (skku.edu → g.skku.edu)</p>
      {editable && (
        <form
          noValidate
          className="flex gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            addDomain.mutate(
              { schoolId: school.id, domain: domain.trim() },
              {
                onSuccess: () => {
                  setDomain('')
                  toast.show('도메인을 더했어요', 'ok')
                },
                onError: (err) => toast.show(err.message, 'error'),
              },
            )
          }}
        >
          <input
            aria-label={`${school.shortName} 이메일 도메인 더하기`}
            className={`${inputClass} h-11 min-w-0 flex-1`}
            autoCapitalize="none"
            placeholder="새 도메인"
            value={domain}
            onChange={(e) => setDomain(e.target.value)}
          />
          <Button type="submit" variant="secondary" loading={addDomain.isPending} disabled={!domain.trim()} className="h-11 shrink-0">
            더하기
          </Button>
        </form>
      )}
    </div>
  )
}

/** 학과 기수 칸: 비우면 학교의 최신 기수 (null) */
function cohortOrNull(value: string): number | null {
  const n = Number(value)
  return value.trim() && Number.isInteger(n) && n >= 1 ? n : null
}

function DepartmentRow({ d, editable }: { d: Department; editable: boolean }) {
  const { updateDepartment } = useSchoolAdmin()
  const toast = useToast()
  const [editing, setEditing] = useState(false)
  const [name, setName] = useState(d.name)
  const [shortName, setShortName] = useState(d.shortName)
  const [graduateSchool, setGraduateSchool] = useState(d.graduateSchool ?? '')
  const [latestCohort, setLatestCohort] = useState(d.latestCohort ? String(d.latestCohort) : '')

  function save(active: boolean, message: string) {
    updateDepartment.mutate(
      {
        id: d.id,
        name: name.trim(),
        shortName: shortName.trim(),
        graduateSchool: graduateSchool.trim(),
        latestCohort: cohortOrNull(latestCohort),
        active,
      },
      {
        onSuccess: () => {
          setEditing(false)
          toast.show(message, 'ok')
        },
        onError: (e) => toast.show(e.message, 'error'),
      },
    )
  }

  if (editing) {
    return (
      <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:flex-wrap sm:items-center">
        <input aria-label="학과 이름" className={`${inputClass} h-11 min-w-0 sm:flex-[2]`} value={name} onChange={(e) => setName(e.target.value)} />
        <input
          aria-label="짧은 이름"
          className={`${inputClass} h-11 min-w-0 sm:flex-1`}
          maxLength={10}
          value={shortName}
          onChange={(e) => setShortName(e.target.value)}
        />
        <input
          aria-label="대학원 (학교와 다를 때만)"
          className={`${inputClass} h-11 min-w-0 sm:flex-[1.5]`}
          maxLength={40}
          placeholder="대학원 (다를 때만)"
          value={graduateSchool}
          onChange={(e) => setGraduateSchool(e.target.value)}
        />
        <input
          aria-label="최신 기수 (학교와 다를 때만)"
          className={`${inputClass} h-11 min-w-0 sm:w-28`}
          inputMode="numeric"
          placeholder="최신 기수"
          value={latestCohort}
          onChange={(e) => setLatestCohort(e.target.value.replace(/\D/g, '').slice(0, 3))}
        />
        <span className="flex shrink-0 gap-2">
          <Button size="sm" loading={updateDepartment.isPending} disabled={!name.trim() || !shortName.trim()} onClick={() => save(d.active, '학과를 고쳤어요')}>
            저장
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setEditing(false)}>
            취소
          </Button>
        </span>
      </li>
    )
  }
  return (
    <li className={`flex items-center gap-3 px-4 py-3 ${d.active ? '' : 'bg-surface-2/60'}`}>
      <span className="min-w-0 flex-1">
        <span className={`font-semibold ${d.active ? 'text-ink' : 'text-ink-3 line-through'}`}>{d.name}</span>
        <span className="ml-2 rounded bg-surface-2 px-1.5 py-0.5 text-xs font-bold text-ink-2">{d.shortName}</span>
        {d.graduateSchool && <span className="ml-2 text-xs font-semibold text-ink-2">{d.graduateSchool}</span>}
        {d.latestCohort && <span className="ml-2 text-xs font-semibold text-ink-2">최신 {d.latestCohort}기</span>}
        {!d.active && <span className="ml-2 text-xs font-semibold text-ink-3">숨김</span>}
      </span>
      {editable && (
        <span className="flex shrink-0 gap-1">
          <button
            type="button"
            aria-label={`${d.name} 고치기`}
            onClick={() => setEditing(true)}
            className="flex size-9 items-center justify-center rounded-lg text-ink-3 hover:bg-surface-2 hover:text-ink"
          >
            <Pencil className="size-4" aria-hidden />
          </button>
          <button
            type="button"
            aria-label={d.active ? `${d.name} 숨기기` : `${d.name} 다시 보이기`}
            onClick={() => save(!d.active, d.active ? '숨겼어요. 가입할 때 고를 수 없어요' : '다시 보이게 했어요')}
            className="flex size-9 items-center justify-center rounded-lg text-ink-3 hover:bg-surface-2 hover:text-ink"
          >
            {d.active ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}
          </button>
        </span>
      )}
    </li>
  )
}

function DepartmentList({ school, editable }: { school: School; editable: boolean }) {
  const { addDepartment } = useSchoolAdmin()
  const toast = useToast()
  const [name, setName] = useState('')
  const [shortName, setShortName] = useState('')
  const [graduateSchool, setGraduateSchool] = useState('')
  const [latestCohort, setLatestCohort] = useState('')
  return (
    <div className="flex flex-col gap-2">
      <h4 className="text-sm font-bold text-ink-2">학과</h4>
      {school.departments.length === 0 ? (
        <p className="text-sm text-ink-3">아직 학과가 없어요.</p>
      ) : (
        <ul className="divide-y divide-line rounded-xl border border-line">
          {school.departments.map((d) => (
            <DepartmentRow
              key={`${d.id}-${d.name}-${d.shortName}-${d.graduateSchool}-${d.latestCohort}-${d.active}`}
              d={d}
              editable={editable}
            />
          ))}
        </ul>
      )}
      {editable && (
        <>
          <p className="text-[13px] text-ink-3">숨긴 학과는 가입 때 안 보여요 · 대학원·최신 기수는 학교와 다를 때만</p>
          <form
            noValidate
            className="flex flex-col gap-2 sm:flex-row sm:flex-wrap"
            onSubmit={(e) => {
              e.preventDefault()
              addDepartment.mutate(
                {
                  schoolId: school.id,
                  name: name.trim(),
                  shortName: shortName.trim(),
                  graduateSchool: graduateSchool.trim(),
                  latestCohort: cohortOrNull(latestCohort),
                },
                {
                  onSuccess: () => {
                    setName('')
                    setShortName('')
                    setGraduateSchool('')
                    setLatestCohort('')
                    toast.show('학과를 더했어요', 'ok')
                  },
                  onError: (err) => toast.show(err.message, 'error'),
                },
              )
            }}
          >
            <input
              aria-label={`${school.shortName} 새 학과 이름`}
              className={`${inputClass} h-11 min-w-0 sm:flex-[2]`}
              placeholder="새 학과 이름"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
            <input
              aria-label={`${school.shortName} 새 학과 짧은 이름`}
              className={`${inputClass} h-11 min-w-0 sm:flex-1`}
              maxLength={10}
              placeholder="짧은 이름 (예: 인융)"
              value={shortName}
              onChange={(e) => setShortName(e.target.value)}
            />
            <input
              aria-label={`${school.shortName} 새 학과 대학원`}
              className={`${inputClass} h-11 min-w-0 sm:flex-[1.5]`}
              maxLength={40}
              placeholder="대학원 (다를 때만)"
              value={graduateSchool}
              onChange={(e) => setGraduateSchool(e.target.value)}
            />
            <input
              aria-label={`${school.shortName} 새 학과 최신 기수`}
              className={`${inputClass} h-11 min-w-0 sm:w-28`}
              inputMode="numeric"
              placeholder="최신 기수"
              value={latestCohort}
              onChange={(e) => setLatestCohort(e.target.value.replace(/\D/g, '').slice(0, 3))}
            />
            <Button type="submit" variant="secondary" loading={addDepartment.isPending} disabled={!name.trim() || !shortName.trim()} className="h-11 shrink-0">
              더하기
            </Button>
          </form>
        </>
      )}
    </div>
  )
}

function SchoolCard({ school, editable }: { school: School; editable: boolean }) {
  const [open, setOpen] = useState(false)
  const temp = school.latestCohort === PLACEHOLDER_COHORT
  const departments = school.departments.filter((d) => d.active).length
  return (
    <section className={`${cardClass} overflow-hidden`} aria-label={school.name}>
      <button
        type="button"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className="flex w-full items-center gap-3 px-5 py-4 text-left transition-colors hover:bg-surface-2"
      >
        <span className="min-w-0 flex-1">
          <span className="flex flex-wrap items-center gap-2">
            <SchoolBadge school={school} />
            <span className="text-[17px] font-extrabold text-ink">{school.name}</span>
          </span>
          <span className="mt-1.5 flex flex-wrap gap-x-3 gap-y-1 text-sm text-ink-3">
            {school.graduateSchool && <span>{school.graduateSchool}</span>}
            <span className={temp ? 'font-semibold text-danger-ink' : ''}>
              {temp ? '최신 기수 미정' : `최신 ${school.latestCohort}기`}
            </span>
            <span>학과 {departments}</span>
            <span>도메인 {school.emailDomains.length}</span>
          </span>
        </span>
        <span className="flex shrink-0 items-center gap-1 text-sm font-semibold text-accent-ink">
          {editable ? (open ? '접기' : '고치기') : open ? '접기' : '보기'}
          <ChevronDown className={`size-4 transition-transform ${open ? 'rotate-180' : ''}`} aria-hidden />
        </span>
      </button>
      {open && (
        <div className="flex flex-col gap-6 border-t border-line px-5 py-5">
          {editable && (
            <SchoolInfoForm key={`${school.name}-${school.shortName}-${school.graduateSchool}-${school.latestCohort}`} school={school} />
          )}
          <DomainList school={school} editable={editable} />
          <DepartmentList school={school} editable={editable} />
        </div>
      )}
    </section>
  )
}

function AddSchoolForm() {
  const { addSchool } = useSchoolAdmin()
  const toast = useToast()
  const [name, setName] = useState('')
  const [shortName, setShortName] = useState('')
  const [domain, setDomain] = useState('')
  const [error, setError] = useState<string | null>(null)

  function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    addSchool.mutate(
      // 기수를 정하기 전 — 홈의 할 일에 잡힌다. 동네 이름은 학교 정보에서 넣는다 (그전에는 공식 이름)
      { name: name.trim(), shortName: shortName.trim(), graduateSchool: '', latestCohort: PLACEHOLDER_COHORT, place: '', emailDomain: domain.trim() },
      {
        onSuccess: () => {
          setName('')
          setShortName('')
          setDomain('')
          toast.show('학교를 추가했어요. 학과와 최신 기수도 넣어 주세요', 'ok')
        },
        onError: (err) => setError(err.message),
      },
    )
  }

  return (
    <details className={`${cardClass} group px-5 py-4`}>
      <summary className="flex cursor-pointer list-none items-center gap-1 font-bold text-ink">
        학교 추가
        <ChevronDown className="size-4 text-ink-3 transition-transform group-open:rotate-180" aria-hidden />
        <span className="ml-auto text-sm font-medium text-ink-3">새 학교는 기본 색</span>
      </summary>
      <form onSubmit={submit} className="mt-4 grid gap-3 sm:grid-cols-[1fr_8rem_1fr_auto] sm:items-end" noValidate>
        <Field label="학교 이름">
          {({ id }) => <input id={id} className={inputClass} placeholder="예: 국민대학교" value={name} onChange={(e) => setName(e.target.value)} />}
        </Field>
        <Field label="짧은 이름">
          {({ id }) => (
            <input id={id} className={inputClass} maxLength={10} placeholder="국민대" value={shortName} onChange={(e) => setShortName(e.target.value)} />
          )}
        </Field>
        <Field label="이메일 도메인">
          {({ id }) => (
            <input
              id={id}
              className={inputClass}
              autoCapitalize="none"
              placeholder="예: kookmin.ac.kr"
              value={domain}
              onChange={(e) => setDomain(e.target.value)}
            />
          )}
        </Field>
        <Button type="submit" variant="secondary" loading={addSchool.isPending} disabled={!name.trim() || !shortName.trim() || !domain.trim()}>
          추가
        </Button>
        <div className="sm:col-span-4">
          <FormError message={error} />
        </div>
      </form>
    </details>
  )
}

export function Schools() {
  const schools = useAdminSchools()
  const isOwner = useIsOwner()
  if (schools.isPending) return <Spinner />
  if (!schools.data)
    return <ErrorState message={schools.error?.message ?? '불러오지 못했어요'} onRetry={() => schools.refetch()} />
  return (
    <div className="flex flex-col gap-3">
      <p className="px-1 text-sm text-ink-3">
        {isOwner ? '학과·최신 기수는 공개 자료로 넣은 값이에요. 학교별로 확인해 주세요' : '학교 정보는 대학원장만 고칠 수 있어요'}
      </p>
      {schools.data.map((s) => (
        <SchoolCard key={s.id} school={s} editable={isOwner} />
      ))}
      {isOwner && <AddSchoolForm />}
    </div>
  )
}

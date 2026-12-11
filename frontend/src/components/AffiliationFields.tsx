import { useState } from 'react'
import { useSignupOptions } from '../api/queries'
import type { Department } from '../api/types'
import { cohortLimitOf, graduateSchoolOf } from '../lib/graduateSchool'
import { Field } from './ui'
import { inputClass } from './styles'

interface Props {
  /** 대학원·학과·기수는 학교마다 다르다 */
  schoolId: number | null
  /** 선택 안 했으면 '' */
  cohort: string
  departmentId: number | null
  onCohortChange: (value: string) => void
  /** 대학원을 바꾸면 학과를 다시 고르게 비운다(null) */
  onDepartmentChange: (value: number | null) => void
  /** 기수를 직접 고칠 수 없다 (원우는 가입한 날만 — 내 정보) */
  cohortLocked?: boolean
  /** 지금 학과 이름 — 숨긴 학과면 목록에 없어서 따로 보여 준다 */
  currentDepartmentLabel?: string | null
  /** 가입 버튼을 눌렀는데 비어 있다 (칸 아래 한 줄) */
  cohortError?: string | null
  departmentError?: string | null
}

/**
 * 대학원 → 학과 → 기수 선택. 가입 화면과 관리 화면(원우 프로필 고치기)에서 같이 쓴다.
 * 학교에 대학원이 여럿이면(고려대 SW·AI융합대학원 · 교육대학원 …) 대학원을 먼저 고르고, 그 대학원의 학과만 보인다.
 * 대학원마다 학과 이름이 대학원 이름과 같은 줄이 하나 있다 — 전공이 따로 없으면 학과를 묻지 않고 그 줄을 고르고,
 * 전공이 있으면 "그 외 전공"으로 보인다. 기수는 대학원마다 다를 수 있어 학과 다음에 고른다.
 */
export function AffiliationFields({
  schoolId,
  cohort,
  departmentId,
  onCohortChange,
  onDepartmentChange,
  cohortLocked = false,
  currentDepartmentLabel = null,
  cohortError = null,
  departmentError = null,
}: Props) {
  const { data, isPending, isError } = useSignupOptions()
  const school = data?.schools.find((s) => s.id === schoolId)
  const departments = school?.departments ?? []
  const gradOf = (d: Department) => graduateSchoolOf(d, school)
  const grads = [...new Set(departments.map(gradOf))]
  const mixed = grads.length > 1
  const current = departments.find((d) => d.id === departmentId) ?? null
  /** 대학원만 고르고 학과는 아직 — 고른 학과가 있으면 그 학과의 대학원 */
  const [pickedGrad, setPickedGrad] = useState<string | null>(null)
  const grad = current ? gradOf(current) : pickedGrad
  const shown = mixed ? departments.filter((d) => gradOf(d) === grad) : departments
  const singleInGrad = mixed && shown.length === 1 && shown[0].name === grad

  const limit = cohortLimitOf(current, school)
  const top = Math.max(limit, cohortLocked ? Number(cohort) || 0 : 0)
  const cohorts = Array.from({ length: top }, (_, i) => top - i)
  /** 대학원이 여럿인 학교는 학과를 고른 뒤에 기수 범위가 정해진다 */
  const hiddenCurrent = departmentId !== null && !!school && !current
  const cohortWaiting = mixed && !current && !hiddenCurrent && !cohortLocked

  function pickDepartment(d: Department | null) {
    onDepartmentChange(d?.id ?? null)
    // 새 학과의 기수 범위를 넘는 기수는 다시 고르게 비운다
    if (!cohortLocked && cohort && (!d || Number(cohort) > cohortLimitOf(d, school))) onCohortChange('')
  }

  function pickGrad(name: string) {
    setPickedGrad(name)
    const inGrad = departments.filter((d) => gradOf(d) === name)
    pickDepartment(inGrad.length === 1 ? inGrad[0] : null)
  }

  return (
    <>
      {mixed && (
        <Field
          label="대학원"
          error={isError ? '대학원 목록을 불러오지 못했어요. 새로고침해 주세요' : !grad ? departmentError : null}
        >
          {({ id, describedBy, invalid }) => (
            <select
              id={id}
              name="department"
              aria-describedby={describedBy}
              aria-invalid={invalid || undefined}
              className={inputClass}
              value={grad ?? ''}
              disabled={isPending}
              onChange={(e) => pickGrad(e.target.value)}
            >
              <option value="" disabled>
                {isPending ? '불러오는 중…' : '대학원 선택'}
              </option>
              {grads.map((g) => (
                <option key={g ?? ''} value={g ?? ''}>
                  {g}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}

      {hiddenCurrent && (
        <p className="rounded-xl bg-surface-2 px-4 py-3 text-sm text-ink-2">
          지금 학과: <b className="text-ink">{currentDepartmentLabel ?? '숨긴 학과'}</b> (지금은 고를 수 없는 학과예요)
        </p>
      )}

      {(!mixed || (grad && !singleInGrad)) && (
        <fieldset aria-describedby={departmentError ? 'department-error' : undefined}>
          <legend className="mb-2 text-[15px] font-semibold text-ink">
            학과
            {!mixed && school?.graduateSchool && (
              <span className="ml-1.5 text-sm font-medium text-ink-3">{school.graduateSchool}</span>
            )}
          </legend>
          <div className="grid gap-2">
            {shown.map((d) => {
              const active = departmentId === d.id
              return (
                <label
                  key={d.id}
                  className={`flex min-h-12 cursor-pointer items-center gap-3 rounded-xl border px-4 text-[15px] font-semibold transition-colors has-focus-visible:ring-2 has-focus-visible:ring-accent ${
                    active
                      ? 'border-board bg-board text-on-board'
                      : `${departmentError ? 'border-danger' : 'border-line-strong'} bg-surface text-ink hover:border-ink-3`
                  }`}
                >
                  <input
                    type="radio"
                    name="department"
                    value={d.id}
                    checked={active}
                    onChange={() => pickDepartment(d)}
                    className="sr-only"
                  />
                  <span
                    aria-hidden
                    className={`flex size-5 shrink-0 items-center justify-center rounded-full border-2 ${
                      active ? 'border-accent' : 'border-line-strong'
                    }`}
                  >
                    {active && <span className="size-2.5 rounded-full bg-accent" />}
                  </span>
                  {/* 대학원 이름과 같은 줄 = 그 대학원의 다른 전공 (전공이 따로 있는 대학원에서만 보인다) */}
                  <span className="min-w-0 py-2">{d.name === gradOf(d) && shown.length > 1 ? '그 외 전공' : d.name}</span>
                </label>
              )
            })}
            {school && departments.length === 0 && (
              <p className="rounded-xl bg-surface-2 px-4 py-3 text-sm text-ink-2">
                등록된 학과가 없어요. 대학원장에게 알려 주세요.
              </p>
            )}
          </div>
          {departmentError && (
            <p id="department-error" className="mt-2 text-sm leading-relaxed text-danger-ink">
              {departmentError}
            </p>
          )}
        </fieldset>
      )}

      <Field
        label="기수"
        error={isError ? '기수 목록을 불러오지 못했어요. 새로고침해 주세요' : cohortError}
        hint={
          cohortLocked
            ? '기수는 가입한 날에만 직접 고칠 수 있어요. 바꾸려면 교수⁠·⁠대학원장에게 요청해 주세요'
            : cohortWaiting
              ? '대학원과 학과를 고르면 기수를 고를 수 있어요'
              : school
                ? `1기부터 ${limit}기까지 있어요`
                : undefined
        }
      >
        {({ id, describedBy, invalid }) => (
          <select
            id={id}
            name="cohort"
            aria-describedby={describedBy}
            aria-invalid={invalid || undefined}
            className={inputClass}
            value={cohort}
            disabled={isPending || cohortLocked || cohortWaiting}
            onChange={(e) => onCohortChange(e.target.value)}
          >
            <option value="" disabled>
              {isPending ? '불러오는 중…' : '기수 선택'}
            </option>
            {cohorts.map((c) => (
              <option key={c} value={c}>
                {c}기
              </option>
            ))}
          </select>
        )}
      </Field>
    </>
  )
}

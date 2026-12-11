import type { Department, School } from '../api/types'

/** 학과가 속한 대학원 (학과에 따로 없으면 학교의 대학원) */
export function graduateSchoolOf(
  d: Pick<Department, 'graduateSchool'>,
  school: Pick<School, 'graduateSchool'> | undefined,
): string | null {
  return d.graduateSchool ?? school?.graduateSchool ?? null
}

/** 이 학과 원우가 고를 수 있는 가장 큰 기수 (학과에 따로 없으면 학교의 최신 기수) */
export function cohortLimitOf(
  d: Pick<Department, 'latestCohort'> | null | undefined,
  school: Pick<School, 'latestCohort'> | undefined,
): number {
  return d?.latestCohort ?? school?.latestCohort ?? 0
}

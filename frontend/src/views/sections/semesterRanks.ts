import type { Rank } from '../../api/records'

export function semesterRanks(enrollmentYear: number | undefined, ranks: Rank[]) {
  const byTerm = new Map(ranks.map(row => [row.academicYear, row]))
  const rows: Array<Partial<Rank> & { academicYear: string; termLabel: string }> = []
  if (enrollmentYear) {
    for (let i = 0; i < 8; i++) {
      const yearIndex = Math.floor(i / 2)
      const year = enrollmentYear + yearIndex
      const term = i % 2 + 1
      const academicYear = `${year}-${year + 1}-${term}`
      rows.push({ ...byTerm.get(academicYear), academicYear,
        termLabel: `第${yearIndex + 1}学年 · ${term === 1 ? '上' : '下'}学期` })
      byTerm.delete(academicYear)
    }
  }
  // 入学年之外的排名（转专业、补录等）仍要显示，不能因为不在八学期里就被丢掉
  for (const row of byTerm.values()) rows.push({ ...row, termLabel: '其他学期' })
  return rows
}

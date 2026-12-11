import { z } from 'zod'
import i18next from '../i18next'

export const MutationMarkTypeSchema = z.enum(['MARK', 'NUMBER', 'UNMARKED'])
export type TMutationMarkType = z.infer<typeof MutationMarkTypeSchema>

export const MutationMarkSchema = z.object({
  mark: z.string().nullish(),
  type: MutationMarkTypeSchema.nullish(),
  description: z.string().nullish(),
})

export const MutationMarkTypeEnum = MutationMarkTypeSchema.enum

export type TMutationMark = z.infer<typeof MutationMarkSchema>

export const EditionFilterSchema = MutationMarkSchema.extend({
  type: MutationMarkTypeSchema.or(z.literal('NONE')).nullish(),
})

export type EditionFilter = z.infer<typeof EditionFilterSchema>

export const editionKey = ({ type, mark }: EditionFilter) =>
  JSON.stringify([type, mark ?? null])

export function getEditionFilterLabel(item: EditionFilter): string {
  if (item.type === 'NONE')
    return i18next.t('plan_digitalization_modal.no_edition')
  if (item.type === 'UNMARKED')
    return i18next.t('plan_digitalization_modal.unmarked_edition')
  return getMutationMarkLabel({ ...item, type: item.type })
}

export const createEmptyMutationMark = (): TMutationMark => ({
  mark: '',
  type: MutationMarkTypeEnum.MARK,
  description: '',
})

export const UNMARKED_MUTATION_MARK_SYMBOL = '✓'

export function isUnmarkedMutationMark(
  value: TMutationMark | null | undefined
): boolean {
  return value?.type === MutationMarkTypeEnum.UNMARKED
}

export function hasMutationMark(
  value: TMutationMark | null | undefined
): boolean {
  if (!value) return false
  if (isUnmarkedMutationMark(value)) return true

  return !!value.mark?.trim()
}

export function getMutationMarkLabel(
  value: TMutationMark,
  unmarkedFormat: 'short' | 'long' = 'short'
): string {
  if (isUnmarkedMutationMark(value)) {
    return unmarkedFormat === 'long'
      ? i18next.t('common.unmarked')
      : UNMARKED_MUTATION_MARK_SYMBOL
  }
  if (!value || !value.mark) return '-'

  return value.mark + (value.description ? ` (${value.description})` : '')
}

export function getMutationMarkCompoundValue(
  value: TMutationMark
): string | null | undefined {
  if (isUnmarkedMutationMark(value)) return UNMARKED_MUTATION_MARK_SYMBOL
  if (!value || !value.mark) return value?.mark ?? undefined

  return value.mark + (value.description ? ` (${value.description})` : '')
}

export function repairMutationMark(
  value: TMutationMark | undefined
): TMutationMark {
  if (!value) return createEmptyMutationMark()

  return {
    ...value,
    type: value.type ?? MutationMarkTypeEnum.MARK,
    mark: isUnmarkedMutationMark(value) ? '' : (value.mark?.trim() ?? ''),
    description: isUnmarkedMutationMark(value)
      ? ''
      : (value.description?.trim() ?? ''),
  }
}

import dayjs from 'dayjs'
import { type TFunction } from 'i18next'
import { useMutationListQuery } from '@/api/mutation'
import { useLanguageCode } from '@/hooks/useLanguageCode'
import { getEditionFilterLabel } from '@/utils/mutationMark'
import {
  type TReplacementSourceParameters,
  type TTemplateSpecimen,
} from '@/components/prepare-scan-modal/schemas/schemas'

export const getNumberLabel = (specimen: TTemplateSpecimen, t: TFunction) => {
  if (specimen.number)
    return t('prepare_scan_modal.content_template.issue_number_label', {
      number: specimen.number,
    })
  if (specimen.attachmentNumber)
    return t(
      specimen.name
        ? 'prepare_scan_modal.content_template.named_attachment_number_label'
        : 'prepare_scan_modal.content_template.attachment_number_label',
      {
        name: specimen.name,
        number: specimen.attachmentNumber,
      }
    )
  return t('prepare_scan_modal.content_template.unknown_number_label')
}

export const getDateLabel = (date: string) => dayjs(date).format('DD. MM. YYYY')

export const useSpecimenVariantLabel = () => {
  const { data: mutations } = useMutationListQuery()
  const { languageCode } = useLanguageCode()

  return (specimen: TTemplateSpecimen | null | undefined) => {
    if (!specimen) return undefined
    const mutation = mutations?.find(({ id }) => id === specimen.mutationId)
      ?.name[languageCode]
    const mark = specimen.mutationMark
    const edition =
      mark &&
      getEditionFilterLabel(
        mark.type === 'MARK' && !mark.mark ? { type: 'NONE' } : mark
      )
    return [mutation ?? specimen.mutationId, edition].filter(Boolean).join(' ')
  }
}

export const isOutsideSelectedVariant = (
  specimen: TTemplateSpecimen,
  parameters: TReplacementSourceParameters
) => {
  if (
    parameters.mutation &&
    specimen.mutationId &&
    parameters.mutation.id !== specimen.mutationId
  )
    return true

  const selected = parameters.mutationalEdition
  const actual = specimen.mutationMark
  if (!selected || !actual) return false
  if (selected.type === 'NONE') return actual.type !== 'MARK' || !!actual.mark
  return (
    (!!selected.type && selected.type !== actual.type) ||
    (!!selected.mark && selected.mark !== actual.mark)
  )
}

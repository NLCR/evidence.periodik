import CheckIcon from '@mui/icons-material/Check'
import WarningIcon from '@mui/icons-material/PriorityHigh'
import VisibilityIcon from '@mui/icons-material/Visibility'
import VisibilityOffIcon from '@mui/icons-material/VisibilityOff'
import { Box, Card, CardContent, Stack, Typography } from '@mui/material'
import { noop } from 'lodash'
import { useTranslation } from 'react-i18next'
import { useOwnerListQuery } from '@/api/owner'
import IconCheckbox from '@/components/form/IconCheckbox'
import ReplacementSourceInput from '@/components/prepare-scan-modal/steps/common/ReplacementSourceInput'
import type {
  TTemplate,
  TMainReplacement,
  TReplacement,
  TTemplateSpecimen,
} from '@/components/prepare-scan-modal/schemas/schemas'
import {
  getDateLabel,
  getNumberLabel,
  useSpecimenVariantLabel,
} from '@/components/prepare-scan-modal/steps/template/utils/specimenLabels'
import theme from '@/theme'
import ItemVisibilityActionsMenu from './ItemVisibilityActionsMenu'

type TSpecimenReplacementViewOnlyRow = {
  replacement: TReplacement
  replacementIndex: number
}

type Props = {
  specimen: TTemplateSpecimen
  isMainReplacement: boolean
  mainScanVisible: boolean
  showHiddenTasks?: boolean
  replacementRows: TSpecimenReplacementViewOnlyRow[]
  mainReplacement: TMainReplacement | null
  allowVisibilityChanges?: boolean
  itemPath?: `items.${number}`
  note: string
}

const SpecimenItemViewOnly = ({
  specimen,
  isMainReplacement,
  mainScanVisible,
  showHiddenTasks = false,
  replacementRows,
  mainReplacement,
  allowVisibilityChanges = false,
  itemPath = undefined,
  note,
}: Props) => {
  const { t } = useTranslation()
  const { data: owners } = useOwnerListQuery()
  const getVariantLabel = useSpecimenVariantLabel()
  const sourceLabel = mainReplacement?.volume.volumeId
    ? getVariantLabel(mainReplacement.sourceSpecimen)
    : null

  if (allowVisibilityChanges && !itemPath)
    throw new Error('Cannot allow visibilityChanges without providing itemPath')

  return (
    <Card
      variant="outlined"
      sx={{
        paddingX: 1,
        borderRadius: 0,
        borderLeftColor: isMainReplacement ? 'red' : 'green',
        borderLeftWidth: 3,
      }}
    >
      <CardContent
        sx={{ paddingX: 1, paddingY: 0.5, ':last-child': { pb: 0.5 } }}
      >
        <Stack justifyContent={'space-between'} direction={'row'}>
          <Stack direction="row" spacing={1} alignItems="center">
            <Typography variant="h6" sx={{ fontWeight: 600 }}>
              {getNumberLabel(specimen, t)}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              (
              {specimen.publicationDate
                ? getDateLabel(specimen.publicationDate)
                : '-'}
              )
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {getVariantLabel(specimen)}
            </Typography>
          </Stack>
          <Stack direction="row" spacing={1} alignItems="center">
            <Stack direction="row" spacing={1} alignItems="center">
              {isMainReplacement ? (
                <WarningIcon color="error" fontSize="small" />
              ) : (
                <CheckIcon color="success" fontSize="small" />
              )}
              <Typography>
                {t(
                  isMainReplacement
                    ? 'prepare_scan_modal.content_template.replace_label'
                    : 'prepare_scan_modal.content_template.scan_from_volume'
                )}
              </Typography>
            </Stack>
            {allowVisibilityChanges && itemPath ? (
              <Stack direction="row" spacing={1} alignItems="center">
                <IconCheckbox<TTemplate>
                  name={`${itemPath}.mainScan.visible`}
                  IconFalse={<VisibilityOffIcon />}
                  IconTrue={<VisibilityIcon />}
                />
                <ItemVisibilityActionsMenu itemPath={itemPath} />
              </Stack>
            ) : null}
          </Stack>
        </Stack>

        {isMainReplacement && (showHiddenTasks || mainScanVisible) && (
          <>
            <ReplacementSourceInput
              viewOnly
              value={
                mainReplacement?.volume.volumeId
                  ? {
                      ...mainReplacement.volume,
                      mutation: null,
                      mutationEdition: null,
                    }
                  : (mainReplacement?.volume ?? {})
              }
              onChange={noop}
            />
            {sourceLabel && (
              <Typography variant="body2">
                {t(
                  'prepare_scan_modal.content_template.replacement_specimen_variant',
                  { variant: sourceLabel }
                )}
              </Typography>
            )}
          </>
        )}

        {replacementRows.length > 0 && (
          <Box mt={1} paddingLeft={0} marginLeft={-4}>
            <Stack spacing={1} alignItems="flex-start" direction={'row'}>
              <Typography
                sx={{
                  mb: 0,
                  fontWeight: 600,
                  transform: 'translateY(-10px) rotate(-90deg)',
                  transformOrigin: 'right center',
                }}
              >
                {t('prepare_scan_modal.content_template.replacements_label')}
              </Typography>
              <Box
                sx={{
                  border: '1px solid #ddd',
                  borderRadius: 1,
                  p: '0.25rem 1rem',
                  width: '100%',
                  backgroundColor: '#fafafa',
                }}
              >
                <table style={{ width: '100%' }}>
                  <thead
                    style={{
                      textTransform: 'uppercase',
                      fontSize: '0.65rem',
                      color: theme.palette.primary.main,
                      textAlign: 'left',
                    }}
                  >
                    <tr>
                      <th style={{ textAlign: 'left' }}>
                        {t('common.fields.signature')}
                      </th>
                      <th style={{ textAlign: 'left' }}>
                        {t('common.fields.owner')}
                      </th>
                      <th style={{ textAlign: 'left' }}>
                        {t(
                          'prepare_scan_modal.content_template.replacement_barcode'
                        )}
                      </th>
                      <th style={{ textAlign: 'left' }}>
                        {t('common.fields.mutation')} /{' '}
                        {t('common.fields.mutation_mark')}
                      </th>
                      <th style={{ textAlign: 'left' }}>
                        {t('prepare_scan_modal.content_template.pages_label')}
                      </th>
                      {/*eslint-disable-next-line jsx-a11y/control-has-associated-label*/}
                      {allowVisibilityChanges && itemPath ? <th></th> : null}
                    </tr>
                  </thead>
                  <tbody>
                    {replacementRows.map(
                      ({ replacement, replacementIndex }) => (
                        <tr key={replacementIndex}>
                          <td>{replacement.volume.signature || '-'}</td>
                          <td>
                            {owners?.find(
                              (owner) =>
                                owner.sigla === replacement.volume.owner
                            )?.shorthand ??
                              replacement.volume.owner ??
                              '-'}
                          </td>
                          <td>{replacement.volume.barcode || '-'}</td>
                          <td>
                            {(replacement.volume.volumeId
                              ? getVariantLabel(replacement.sourceSpecimen)
                              : [
                                  replacement.volume.mutation,
                                  replacement.volume.mutationEdition,
                                ]
                                  .filter(Boolean)
                                  .join(' ')) || '-'}
                          </td>
                          <td>{replacement.pages.join(', ') || '-'}</td>
                          {allowVisibilityChanges && itemPath ? (
                            <td>
                              <IconCheckbox
                                name={`${itemPath}.pageReplacements.${replacementIndex}.visible`}
                                size="small"
                                IconTrue={<VisibilityIcon />}
                                IconFalse={<VisibilityOffIcon />}
                              />
                            </td>
                          ) : null}
                        </tr>
                      )
                    )}
                  </tbody>
                </table>
              </Box>
            </Stack>
          </Box>
        )}

        {note && (
          <Typography>
            {t('prepare_scan_modal.content_template.note_label')} {note}
          </Typography>
        )}
      </CardContent>
    </Card>
  )
}

export default SpecimenItemViewOnly

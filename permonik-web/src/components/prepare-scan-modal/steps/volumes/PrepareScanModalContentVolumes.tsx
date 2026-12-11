import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Divider from '@mui/material/Divider'
import MenuItem from '@mui/material/MenuItem'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
import Alert from '@mui/material/Alert'
import { useTranslation } from 'react-i18next'
import { useFormContext, useWatch } from 'react-hook-form'
import { useCalculatedFillIndexQuery } from '@/api/volumeCalculatedFillIndex'
import { useMutationListQuery } from '@/api/mutation'
import {
  useReplacementVariantOptionsQuery,
  type useReplacementSourceCandidatesQuery,
} from '@/api/replacementSourceCandidates'
import { useLanguageCode } from '@/hooks/useLanguageCode'
import { editionKey, getEditionFilterLabel } from '@/utils/mutationMark'
import { type TScanTemplateSettings } from '../../schemas/schemas'
import FillIndexIndicator from '../../../FillIndexIndicator'
import FormCheckbox from '../../../form/FormCheckbox'
import ReplacementSourcesSelection from './ReplacementSourcesSelection'

type Props = {
  volumeId: string
  candidatesQuery: ReturnType<typeof useReplacementSourceCandidatesQuery>
}

const PrepareScanModalContentVolumes = ({
  volumeId,
  candidatesQuery,
}: Props) => {
  const { t } = useTranslation()
  const { languageCode } = useLanguageCode()
  const { control, setValue } = useFormContext<TScanTemplateSettings>()
  const {
    data: options,
    isError: optionsError,
    refetch,
  } = useReplacementVariantOptionsQuery(volumeId)
  const { data: mutations } = useMutationListQuery()

  const primaryVolumeFillIndex = useWatch({
    control,
    name: 'primaryVolumeFillIndex',
  })
  const issues = useWatch({ control, name: 'issues' })
  const replacementSources = useWatch({ control, name: 'replacementSources' })
  const parameters = useWatch({ control, name: 'replacementSourcesParameters' })

  const mutationIds = new Set(options?.map(({ mutationId }) => mutationId))
  if (parameters.mutation) mutationIds.add(parameters.mutation.id)
  const mutationOptions = Array.from(mutationIds, (id) => ({
    value: id,
    label:
      mutations?.find((mutation) => mutation.id === id)?.name[languageCode] ??
      id,
  })).sort((a, b) => a.label.localeCompare(b.label, languageCode))
  const editions = new Map(
    options
      ?.find(({ mutationId }) => mutationId === parameters.mutation?.id)
      ?.mutationalEditions.map((edition) => [editionKey(edition), edition])
  )
  if (parameters.mutationalEdition)
    editions.set(
      editionKey(parameters.mutationalEdition),
      parameters.mutationalEdition
    )
  const editionOptions = Array.from(editions, ([value, edition]) => ({
    value,
    label: getEditionFilterLabel(edition),
  }))
  const selectedMutation = mutationOptions.find(
    (option) => option.value === parameters.mutation?.id
  )
  const selectedEdition = parameters.mutationalEdition
  const selectedVariantLabel = [
    selectedMutation?.label,
    selectedEdition && getEditionFilterLabel(selectedEdition),
  ]
    .filter(Boolean)
    .join(' ')

  const { data: calculatedPrimaryFillIndex } = useCalculatedFillIndexQuery(
    volumeId,
    {
      issues,
      replacementSourcesParameters: parameters,
      replacementSourcesIds: [],
    }
  )
  const { data: calculatedFillIndex } = useCalculatedFillIndexQuery(volumeId, {
    issues,
    replacementSourcesParameters: parameters,
    replacementSourcesIds: replacementSources.flatMap((source) =>
      source.volumeId ? [source.volumeId] : []
    ),
  })

  return (
    <Stack spacing={2} divider={<Divider />}>
      <Stack spacing={0.5}>
        <Typography variant="body2">
          {t('prepare_scan_modal.content_volumes.primary_fill_index')}{' '}
          <FillIndexIndicator
            value={calculatedPrimaryFillIndex ?? primaryVolumeFillIndex}
            displayHint
          />
        </Typography>
        <Typography variant="body2">
          {t('prepare_scan_modal.content_volumes.result_fill_index')}{' '}
          <FillIndexIndicator
            value={calculatedFillIndex ?? primaryVolumeFillIndex}
            displayHint
          />
        </Typography>
      </Stack>
      <Stack component="section" spacing={1.5}>
        <Typography variant="h6" component="h2">
          {t('prepare_scan_modal.content_volumes.scan_scope')}
        </Typography>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <TextField
            select
            fullWidth
            label={t('prepare_scan_modal.content_volumes.scope_field')}
            value={parameters.mutation?.id ?? ''}
            slotProps={{
              inputLabel: { shrink: true },
              select: { displayEmpty: true },
            }}
            onChange={({ target: { value } }) =>
              setValue(
                'replacementSourcesParameters',
                {
                  ...parameters,
                  mutation: value ? { id: value } : null,
                  mutationalEdition: null,
                },
                { shouldDirty: true }
              )
            }
          >
            <MenuItem value="">
              {t('prepare_scan_modal.content_volumes.whole_volume')}
            </MenuItem>
            {mutationOptions.map(({ value, label }) => (
              <MenuItem key={value} value={value}>
                {label}
              </MenuItem>
            ))}
          </TextField>
          {selectedMutation && (
            <TextField
              select
              fullWidth
              label={t('common.fields.mutation_mark')}
              value={selectedEdition ? editionKey(selectedEdition) : ''}
              slotProps={{
                inputLabel: { shrink: true },
                select: { displayEmpty: true },
              }}
              onChange={({ target: { value } }) =>
                setValue(
                  'replacementSourcesParameters.mutationalEdition',
                  editions.get(value) ?? null,
                  { shouldDirty: true }
                )
              }
            >
              <MenuItem value="">
                {t('prepare_scan_modal.content_volumes.all_editions')}
              </MenuItem>
              {editionOptions.map(({ value, label }) => (
                <MenuItem key={value} value={value}>
                  {label}
                </MenuItem>
              ))}
            </TextField>
          )}
        </Stack>
        {optionsError && !options && (
          <Alert
            severity="error"
            action={
              <Button color="inherit" onClick={() => void refetch()}>
                {t('common.retry_fetch')}
              </Button>
            }
          >
            {t('prepare_scan_modal.content_volumes.variant_load_error')}
          </Alert>
        )}
      </Stack>
      <Box component="section">
        <Typography variant="h6" component="h2">
          {t('prepare_scan_modal.content_volumes.source_conditions')}
        </Typography>
        <Typography variant="body2" color="text.secondary">
          {t('prepare_scan_modal.content_volumes.required_source_conditions')}{' '}
          {[
            t('common.fields.meta_title'),
            t('prepare_scan_modal.content_volumes.time_overlap'),
            parameters.mutation && t('common.fields.mutation'),
            parameters.mutationalEdition && t('common.fields.mutation_mark'),
            parameters.owner && t('common.fields.owner'),
          ]
            .filter(Boolean)
            .join(', ')}
        </Typography>
        <FormCheckbox
          name="replacementSourcesParameters.owner"
          label={t('prepare_scan_modal.content_volumes.keep_owner')}
        />
      </Box>
      <Stack component="section" spacing={1.5}>
        <Typography variant="h6" component="h2">
          {t('prepare_scan_modal.content_volumes.replacement_sources_title')}
        </Typography>
        <ReplacementSourcesSelection
          volumeId={volumeId}
          selectedVariantLabel={selectedVariantLabel}
          candidatesQuery={candidatesQuery}
        />
      </Stack>
    </Stack>
  )
}

export default PrepareScanModalContentVolumes

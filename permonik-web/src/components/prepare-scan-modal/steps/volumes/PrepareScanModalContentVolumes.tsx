import Box from '@mui/material/Box'
import Checkbox from '@mui/material/Checkbox'
import FormControlLabel from '@mui/material/FormControlLabel'
import MenuItem from '@mui/material/MenuItem'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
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
import {
  type EnabledReplacementVariants,
  type TScanTemplateSettings,
} from '../../schemas/schemas'
import FillIndexIndicator from '../../../FillIndexIndicator'
import FormCheckbox from '../../../form/FormCheckbox'
import ReplacementSourcesSelection from './ReplacementSourcesSelection'

type Props = {
  volumeId: string
  enabledVariants: EnabledReplacementVariants
  onEnabledVariantsChange: (enabled: EnabledReplacementVariants) => void
  variantIncomplete: boolean
  candidatesQuery: ReturnType<typeof useReplacementSourceCandidatesQuery>
}

type VariantSelectProps = {
  label: string
  selectLabel: string
  checked: boolean
  onCheckedChange: (checked: boolean) => void
  options: { value: string; label: string }[]
  selected: string
  onSelect: (value: string) => void
}

const VariantSelect = ({
  label,
  selectLabel,
  checked,
  onCheckedChange,
  options,
  selected,
  onSelect,
}: VariantSelectProps) => (
  <Box
    sx={{
      display: 'grid',
      alignItems: 'center',
      gap: 1.5,
      gridTemplateColumns: {
        xs: 'minmax(0, 1fr)',
        sm: '12rem minmax(0, 16rem)',
      },
    }}
  >
    <FormControlLabel
      label={label}
      sx={{ mx: 0 }}
      control={
        <Checkbox
          checked={checked}
          disabled={!checked && options.length === 0}
          onChange={(_, value) => onCheckedChange(value)}
        />
      }
    />
    {checked && (
      <TextField
        select
        fullWidth
        size="small"
        required
        label={selectLabel}
        value={selected}
        onChange={(event) => onSelect(event.target.value)}
      >
        {options.map((option) => (
          <MenuItem key={option.value} value={option.value}>
            {option.label}
          </MenuItem>
        ))}
      </TextField>
    )}
  </Box>
)

const PrepareScanModalContentVolumes = ({
  volumeId,
  enabledVariants,
  onEnabledVariantsChange,
  variantIncomplete,
  candidatesQuery,
}: Props) => {
  const { t } = useTranslation()
  const { languageCode } = useLanguageCode()
  const { control, setValue } = useFormContext<TScanTemplateSettings>()
  const { data: options } = useReplacementVariantOptionsQuery(volumeId)
  const { data: mutations } = useMutationListQuery()

  const primaryVolumeFillIndex = useWatch({
    control,
    name: 'primaryVolumeFillIndex',
  })
  const issues = useWatch({ control, name: 'issues' })
  const replacementSources = useWatch({ control, name: 'replacementSources' })
  const parameters = useWatch({ control, name: 'replacementSourcesParameters' })

  const mutationIds = new Set(options?.mutationIds)
  if (parameters.mutation) mutationIds.add(parameters.mutation.id)
  const mutationOptions = Array.from(mutationIds, (id) => ({
    value: id,
    label:
      mutations?.find((mutation) => mutation.id === id)?.name[languageCode] ??
      id,
  })).sort((a, b) => a.label.localeCompare(b.label, languageCode))
  const editions = new Map(
    options?.mutationalEditions.map((edition) => [editionKey(edition), edition])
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

  const toggleVariant = (
    key: keyof EnabledReplacementVariants,
    value: boolean
  ) => {
    onEnabledVariantsChange({ ...enabledVariants, [key]: value })
    if (!value)
      setValue(`replacementSourcesParameters.${key}`, null, {
        shouldDirty: true,
      })
  }

  const { data: calculatedPrimaryFillIndex } = useCalculatedFillIndexQuery(
    variantIncomplete ? undefined : volumeId,
    {
      issues,
      replacementSourcesParameters: parameters,
      replacementSourcesIds: [],
    }
  )
  const { data: calculatedFillIndex } = useCalculatedFillIndexQuery(
    variantIncomplete ? undefined : volumeId,
    {
      issues,
      replacementSourcesParameters: parameters,
      replacementSourcesIds: replacementSources.flatMap((source) =>
        source.volumeId ? [source.volumeId] : []
      ),
    }
  )

  return (
    <Box gap={2} display={'flex'} flexDirection={'column'}>
      <Typography>
        {t('prepare_scan_modal.content_volumes.primary_fill_index')}{' '}
        <FillIndexIndicator
          value={calculatedPrimaryFillIndex ?? primaryVolumeFillIndex}
          displayHint
        />
      </Typography>
      <Typography>
        {t('prepare_scan_modal.content_volumes.result_fill_index')}{' '}
        <FillIndexIndicator
          value={calculatedFillIndex ?? primaryVolumeFillIndex}
          displayHint
        />
      </Typography>
      <Box>
        <Typography variant="h6">
          {t('prepare_scan_modal.content_volumes.keep_title')}
        </Typography>
        <Stack spacing={1.5}>
          <FormCheckbox
            disabled
            name="replacementSourcesParameters.metatitle"
            label={t('common.fields.meta_title')}
          />
          <FormCheckbox
            disabled
            name="replacementSourcesParameters.timeOverlap"
            label={t('prepare_scan_modal.content_volumes.time_overlap')}
          />
          <VariantSelect
            label={t('common.fields.mutation')}
            selectLabel={t(
              'prepare_scan_modal.content_volumes.select_mutation'
            )}
            checked={enabledVariants.mutation}
            onCheckedChange={(value) => toggleVariant('mutation', value)}
            options={mutationOptions}
            selected={parameters.mutation?.id ?? ''}
            onSelect={(id) =>
              setValue(
                'replacementSourcesParameters.mutation',
                { id },
                { shouldDirty: true }
              )
            }
          />
          <VariantSelect
            label={t('common.fields.mutation_mark')}
            selectLabel={t(
              'prepare_scan_modal.content_volumes.select_mutational_edition'
            )}
            checked={enabledVariants.mutationalEdition}
            onCheckedChange={(value) =>
              toggleVariant('mutationalEdition', value)
            }
            options={editionOptions}
            selected={selectedEdition ? editionKey(selectedEdition) : ''}
            onSelect={(key) =>
              setValue(
                'replacementSourcesParameters.mutationalEdition',
                editions.get(key) ?? null,
                { shouldDirty: true }
              )
            }
          />
          <FormCheckbox
            name="replacementSourcesParameters.owner"
            label={t('common.fields.owner')}
          />
        </Stack>
      </Box>

      <Box gap={1} display={'flex'} flexDirection={'column'}>
        <Typography variant="h6">
          {t('prepare_scan_modal.content_volumes.replacement_sources_title')}
        </Typography>
        {!variantIncomplete && (
          <ReplacementSourcesSelection
            volumeId={volumeId}
            selectedVariantLabel={selectedVariantLabel}
            candidatesQuery={candidatesQuery}
          />
        )}
      </Box>
    </Box>
  )
}

export default PrepareScanModalContentVolumes

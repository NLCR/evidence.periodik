import DescriptionOutlinedIcon from '@mui/icons-material/DescriptionOutlined'
import Box from '@mui/material/Box'
import Skeleton from '@mui/material/Skeleton'
import Tooltip from '@mui/material/Tooltip'
import { useTranslation } from 'react-i18next'
import {
  getTemplateStateLabel,
  type TemplateState,
  templateStateColors,
} from '@/components/prepare-scan-modal/schemas/templateStateSchema'

const indicatorPosition = { mr: -0.5 }

type Props = {
  state: TemplateState | undefined
  loading: boolean
}

const VolumeTemplateStateIndicator = ({ state, loading }: Props) => {
  const { t } = useTranslation()
  if (loading) {
    return (
      <Skeleton
        variant="rounded"
        width={20}
        height={20}
        aria-hidden
        sx={indicatorPosition}
      />
    )
  }
  if (!state) return null

  const label = t('specimens_overview.volume_template_status', {
    state: getTemplateStateLabel(state),
  })

  return (
    <Tooltip title={label}>
      <Box
        component="span"
        role="img"
        aria-label={label}
        sx={{
          ...indicatorPosition,
          display: 'inline-flex',
          color: templateStateColors[state],
        }}
      >
        <DescriptionOutlinedIcon fontSize="small" />
      </Box>
    </Tooltip>
  )
}

export default VolumeTemplateStateIndicator

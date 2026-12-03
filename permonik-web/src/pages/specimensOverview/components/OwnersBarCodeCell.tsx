import { type FC } from 'react'
import { useTranslation } from 'react-i18next'
import { type TFunction } from 'i18next'
import { Link as RouterLink, useParams } from 'react-router-dom'
import Box from '@mui/material/Box'
import Tooltip from '@mui/material/Tooltip'
import { green, grey, orange, red } from '@mui/material/colors'
import DriveFileMoveOutlinedIcon from '@mui/icons-material/DriveFileMoveOutlined'
import { type TSpecimenOverview } from '@/schema/specimen'
import { type TemplateState } from '@/components/prepare-scan-modal/schemas/templateStateSchema'
import { damageTypes } from '@/utils/constants'
import { generateVolumeUrlWithParams } from '@/utils/generateVolumeUrlWithParams'
import theme from '@/theme'
import VolumeTemplateStateIndicator from './VolumeTemplateStateIndicator'

const getSpecimenState = (sp: TSpecimenOverview, t: TFunction) => {
  if (sp.damageTypes) {
    if (!sp.damageTypes.length) {
      return (
        <Tooltip title={t('tooltip_states.uncontrolled')}>
          <Box
            sx={(theme) => ({
              width: '15px',
              height: '15px',
              borderRadius: '50%',
              border: `1px solid ${theme.palette.grey['700']}`,
              backgroundColor: grey['100'],
            })}
          />
        </Tooltip>
      )
    }
    if (sp.damageTypes.includes('ChS')) {
      return (
        <Tooltip title={t('tooltip_states.missing_page')}>
          <Box
            sx={(theme) => ({
              width: '15px',
              height: '15px',
              borderRadius: '50%',
              border: `1px solid ${theme.palette.grey['700']}`,
              backgroundColor: red['700'],
            })}
          />
        </Tooltip>
      )
    }
    if (sp.damageTypes.some((st) => damageTypes.includes(st) && st !== 'OK')) {
      return (
        <Tooltip title={t('tooltip_states.damaged_document')}>
          <Box
            sx={(theme) => ({
              width: '15px',
              height: '15px',
              borderRadius: '50%',
              border: `1px solid ${theme.palette.grey['700']}`,
              backgroundColor: orange['700'],
            })}
          />
        </Tooltip>
      )
    }

    return (
      <Tooltip title={t('tooltip_states.complete')}>
        <Box
          sx={(theme) => ({
            width: '15px',
            height: '15px',
            borderRadius: '50%',
            border: `1px solid ${theme.palette.grey['700']}`,
            backgroundColor: green['700'],
          })}
        />
      </Tooltip>
    )
  }

  return (
    <Tooltip title={t('tooltip_states.uncontrolled')}>
      <Box
        sx={(theme) => ({
          width: '15px',
          height: '15px',
          borderRadius: '50%',
          border: `1px solid ${theme.palette.grey['700']}`,
          backgroundColor: theme.palette.grey['100'],
        })}
      />
    </Tooltip>
  )
}

const OwnersBarCodeCell: FC<{
  row: TSpecimenOverview
  templateState: TemplateState | undefined
  templateStateLoading: boolean
  setModalData: (row: TSpecimenOverview) => void
}> = ({ row, templateState, templateStateLoading, setModalData }) => {
  const { t, i18n } = useTranslation()

  const { metaTitleId } = useParams()

  return (
    <Box
      sx={{
        display: 'flex',
        gap: 0.75,
        alignItems: 'center',
        justifyContent: 'center',
        flexWrap: 'nowrap',
      }}
    >
      <VolumeTemplateStateIndicator
        state={templateState}
        loading={templateStateLoading}
      />
      <Box
        sx={{
          textDecoration: 'none',
          color: theme.palette.primary.light,
          transition: 'color 0.1s',
          ':hover': {
            color: theme.palette.primary.main,
          },
          cursor: 'pointer',
          minWidth: 0,
          overflowWrap: 'anywhere',
        }}
        onClick={() => setModalData(row)}
      >
        {row.barCode}
      </Box>
      <Box
        sx={{
          textDecoration: 'none',
          color: theme.palette.primary.light,
          transition: 'color 0.1s',
          ':hover': {
            color: theme.palette.primary.main,
          },
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
        component={RouterLink}
        to={generateVolumeUrlWithParams(
          `/${i18n.resolvedLanguage}/${t('urls.volume_overview')}/${
            row.volumeId
          }`,
          metaTitleId || '',
          row.id
        )}
      >
        <DriveFileMoveOutlinedIcon />
      </Box>
      {getSpecimenState(row, t)}
    </Box>
  )
}

export default OwnersBarCodeCell

import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Box from '@mui/material/Box'
import Typography from '@mui/material/Typography'
import { useManagedVolumeDetailQuery } from '../../api/volume'
import Loader from '../../components/Loader'
import ShowError from '../../components/ShowError'
import ShowInfoMessage from '../../components/ShowInfoMessage'
import { useMutationListQuery } from '../../api/mutation'
import { useOwnerListQuery } from '../../api/owner'
import SpecimensTable from './components/Table'
import { useMetaTitleListQuery } from '../../api/metaTitle'
import InputData from './components/InputData'
import theme from '../../theme'
import { useMeQuery } from '@/api/user'
import VolumePresence from '@/components/VolumePresence'

const VolumeOverview = () => {
  const { volumeId } = useParams()
  const { t } = useTranslation()
  const { data: me } = useMeQuery()

  const {
    data: mutations,
    isLoading: mutationsLoading,
    isError: mutationsError,
  } = useMutationListQuery()
  const {
    data: owners,
    isLoading: ownersLoading,
    isError: ownersError,
  } = useOwnerListQuery()

  const {
    data: volume,
    isLoading: volumeLoading,
    isError: volumeError,
  } = useManagedVolumeDetailQuery(volumeId)
  const {
    data: metaTitles,
    isLoading: metaTitlesLoading,
    isError: metaTitlesError,
  } = useMetaTitleListQuery()

  if (volumeLoading || mutationsLoading || ownersLoading || metaTitlesLoading)
    return <Loader />
  if (volumeError || mutationsError || ownersError || metaTitlesError)
    return <ShowError />
  if (!volume || !mutations || !owners || !metaTitles)
    return <ShowInfoMessage message={t('volume_overview.not_found')} />

  return (
    <>
      {volumeId && me && (
        <VolumePresence key={volumeId} volumeId={volumeId} userId={me.id} />
      )}
      <Box
        sx={{
          display: 'flex',
          gap: '16px',
          width: '100%',
        }}
      >
        <InputData
          volume={volume}
          volumeId={volumeId}
          mutations={mutations}
          owners={owners}
          metaTitles={metaTitles}
        />
        <Box
          sx={{
            display: 'flex',
            flexDirection: 'column',
            padding: '16px',
            backgroundColor: 'white',
            borderRadius: '8px',
            width: '100%',
            overflow: 'auto',
            // boxShadow: theme.shadows[1],
          }}
        >
          <Typography
            sx={{
              marginBottom: '8px',
              color: theme.palette.primary.main,
              fontWeight: 'bold',
              fontSize: '24px',
            }}
          >
            {t('volume_overview.volume_description')}
          </Typography>
          <SpecimensTable volume={volume} />
        </Box>
      </Box>
    </>
  )
}

export default VolumeOverview

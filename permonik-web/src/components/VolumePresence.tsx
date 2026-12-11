import Alert from '@mui/material/Alert'
import Snackbar from '@mui/material/Snackbar'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { publishRealtime, subscribeRealtime } from '@/api/realtime'

const participantsSchema = z.array(
  z.object({
    userId: z.string(),
    name: z.string(),
    mode: z.enum(['VIEWING', 'EDITING']),
  })
)

type Participant = z.infer<typeof participantsSchema>[number]

const VolumePresence = ({
  volumeId,
  userId,
  editing = false,
}: {
  volumeId: string
  userId: string
  editing?: boolean
}) => {
  const { t } = useTranslation()
  const [participants, setParticipants] = useState<Participant[]>([])
  const mode = useRef<Participant['mode']>('VIEWING')
  const send = useRef<(() => void) | null>(null)

  useEffect(() => {
    mode.current = editing ? 'EDITING' : 'VIEWING'
    send.current?.()
  }, [editing])

  useEffect(() => {
    let subscriptionId: string | undefined
    let sequence = 0
    const destination = `/volumes/${volumeId}/presence`
    const renew = () => {
      if (subscriptionId)
        publishRealtime(`/app${destination}`, {
          mode: mode.current,
          subscriptionId,
          sequence: ++sequence,
        })
    }
    send.current = renew
    const unsubscribe = subscribeRealtime(
      `/topic${destination}`,
      ({ body }) => {
        try {
          setParticipants(participantsSchema.parse(JSON.parse(body)))
        } catch {
          setParticipants([])
        }
      },
      (id) => {
        subscriptionId = id
        renew()
      },
      () => {
        subscriptionId = undefined
        setParticipants([])
      }
    )
    const timer = window.setInterval(renew, 15000)
    document.addEventListener('visibilitychange', renew)
    return () => {
      send.current = null
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', renew)
      unsubscribe()
    }
  }, [volumeId])

  const others = participants.filter(
    (participant) => participant.userId !== userId
  )
  const editors = others.filter(({ mode }) => mode === 'EDITING')
  const viewers = others.length - editors.length
  if (!others.length) return null

  return (
    <Snackbar
      open
      anchorOrigin={{ vertical: 'bottom', horizontal: 'left' }}
      sx={{ pointerEvents: 'none' }}
    >
      <Alert
        severity={editors.length ? 'warning' : 'info'}
        role="status"
        sx={{ boxShadow: 3, maxWidth: 420, overflowWrap: 'anywhere' }}
      >
        {editors.length > 0 &&
          t('volume_overview.presence_editors', {
            names: editors.map(({ name }) => name).join(', '),
          })}
        {editors.length > 0 && viewers > 0 && ' · '}
        {viewers > 0 &&
          t('volume_overview.presence_viewers', { count: viewers })}
      </Alert>
    </Snackbar>
  )
}

export default VolumePresence

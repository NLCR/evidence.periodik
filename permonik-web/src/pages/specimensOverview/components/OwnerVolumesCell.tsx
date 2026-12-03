import Box from '@mui/material/Box'
import type { TemplateState } from '@/components/prepare-scan-modal/schemas/templateStateSchema'
import type { TSpecimenOverview } from '@/schema/specimen'
import OwnersBarCodeCell from './OwnersBarCodeCell'

type Props = {
  volumes: ReadonlyMap<string, TSpecimenOverview> | undefined
  canSeeTemplateStates: boolean
  templateStates: ReadonlyMap<string, TemplateState | null>
  loadingVolumeIds: readonly string[]
  setModalData: (specimen: TSpecimenOverview) => void
}

const OwnerVolumesCell = ({
  volumes,
  canSeeTemplateStates,
  templateStates,
  loadingVolumeIds,
  setModalData,
}: Props) => (
  <Box sx={{ display: 'flex', flexDirection: 'column', gap: 0.5, py: 0.5 }}>
    {Array.from(volumes?.values() ?? [], (specimen) => {
      const { volumeId } = specimen
      return (
        <OwnersBarCodeCell
          key={volumeId}
          row={specimen}
          templateState={
            canSeeTemplateStates
              ? (templateStates.get(volumeId) ?? undefined)
              : undefined
          }
          templateStateLoading={
            canSeeTemplateStates && loadingVolumeIds.includes(volumeId)
          }
          setModalData={setModalData}
        />
      )
    })}
  </Box>
)

export default OwnerVolumesCell

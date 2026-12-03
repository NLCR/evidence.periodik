import Checkbox from '@mui/material/Checkbox'
import Stack from '@mui/material/Stack'
import TableCell from '@mui/material/TableCell'
import { useTranslation } from 'react-i18next'

type Props = {
  shorthand: string
  volumes: ReadonlyMap<string, number>
  selectedVolumes: ReadonlyMap<string, number>
  onSelectionChange: (checked: boolean) => void
}

const LibraryColumnHeader = ({
  shorthand,
  volumes,
  selectedVolumes,
  onSelectionChange,
}: Props) => {
  const { t } = useTranslation()
  const checked =
    volumes.size > 0 &&
    [...volumes.keys()].every((id) => selectedVolumes.has(id))

  return (
    <TableCell scope="col">
      <Stack
        direction="row"
        spacing={1}
        alignItems="center"
        justifyContent="space-between"
      >
        {shorthand}
        <Checkbox
          size="small"
          checked={checked}
          slotProps={{
            input: {
              'aria-label': t('plan_digitalization_modal.select_all_library', {
                library: shorthand,
              }),
            },
          }}
          onChange={(event) => onSelectionChange(event.target.checked)}
        />
      </Stack>
    </TableCell>
  )
}

export default LibraryColumnHeader

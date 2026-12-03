import TableCell from '@mui/material/TableCell'
import TableRow from '@mui/material/TableRow'
import { useTranslation } from 'react-i18next'
import { useVolumeManagementStore } from '@/slices/useVolumeManagementStore'
import InputDataTextField from './InputDataTextField'

const InputDataYear = () => {
  const { t } = useTranslation()
  const setYear = useVolumeManagementStore(
    (state) => state.volumeActions.setYear
  )
  const label = t('volume_overview.year')

  return (
    <TableRow>
      <TableCell>{label}</TableCell>
      <TableCell>
        <InputDataTextField
          name="year"
          inputMode="decimal"
          editableData={{
            fieldName: label,
            saveChange: setYear,
            changeShouldNotAffectSpecimen: true,
          }}
        />
      </TableCell>
    </TableRow>
  )
}

export default InputDataYear

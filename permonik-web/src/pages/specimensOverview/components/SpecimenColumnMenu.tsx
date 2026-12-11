import RestartAltIcon from '@mui/icons-material/RestartAlt'
import {
  gridSortModelSelector,
  GridColumnMenu,
  type GridColumnMenuProps,
  useGridApiContext,
  useGridRootProps,
  useGridSelector,
} from '@mui/x-data-grid-pro'
import { type MouseEventHandler } from 'react'
import { useTranslation } from 'react-i18next'

const ClearSortingItem = ({ onClick }: { onClick: MouseEventHandler }) => {
  const { t } = useTranslation()
  const apiRef = useGridApiContext()
  const { slots } = useGridRootProps()

  return (
    <slots.baseMenuItem
      iconStart={<RestartAltIcon fontSize="small" />}
      onClick={(event) => {
        onClick(event)
        apiRef.current.setSortModel([])
      }}
    >
      {t('specimens_overview.sort_clear')}
    </slots.baseMenuItem>
  )
}

const SpecimenColumnMenu = (props: GridColumnMenuProps) => {
  const apiRef = useGridApiContext()
  const sorting = useGridSelector(apiRef, gridSortModelSelector)

  return (
    <GridColumnMenu
      {...props}
      slots={{
        columnMenuClearSortingItem: sorting.length ? ClearSortingItem : null,
      }}
      slotProps={{ columnMenuClearSortingItem: { displayOrder: 11 } }}
    />
  )
}

export default SpecimenColumnMenu

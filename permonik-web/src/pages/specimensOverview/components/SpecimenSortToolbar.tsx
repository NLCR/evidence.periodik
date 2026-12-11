import RestartAltIcon from '@mui/icons-material/RestartAlt'
import Chip from '@mui/material/Chip'
import Stack from '@mui/material/Stack'
import Tooltip from '@mui/material/Tooltip'
import Typography from '@mui/material/Typography'
import {
  gridColumnLookupSelector,
  gridSortModelSelector,
  Toolbar,
  ToolbarButton,
  useGridApiContext,
  useGridSelector,
} from '@mui/x-data-grid-pro'
import { useTranslation } from 'react-i18next'

const SpecimenSortToolbar = () => {
  const { t } = useTranslation()
  const apiRef = useGridApiContext()
  const columns = useGridSelector(apiRef, gridColumnLookupSelector)
  const sorting = useGridSelector(apiRef, gridSortModelSelector).filter(
    ({ sort }) => sort === 'asc' || sort === 'desc'
  )
  const clearLabel = t('specimens_overview.sort_clear')

  return (
    <Toolbar aria-label={t('specimens_overview.sort_label')}>
      <Stack
        direction="row"
        alignItems="center"
        flexWrap="wrap"
        gap={1}
        flex={1}
        aria-live="polite"
      >
        <Typography variant="body2" fontWeight={600}>
          {t('specimens_overview.sort_label')}
        </Typography>
        {sorting.length === 0 ? (
          <Typography variant="body2" color="text.secondary">
            {t('specimens_overview.sort_default')}
          </Typography>
        ) : (
          sorting.map(({ field, sort }, index) => {
            const label =
              columns[field]?.description ?? columns[field]?.headerName ?? field
            const position = index + 1
            const direction = t(
              sort === 'asc'
                ? 'specimens_overview.sort_ascending'
                : 'specimens_overview.sort_descending'
            )
            return (
              <Chip
                key={field}
                size="small"
                variant="outlined"
                label={`${position}. ${label} ${sort === 'asc' ? '↑' : '↓'}`}
                aria-label={`${position}. ${label}, ${direction}`}
              />
            )
          })
        )}
      </Stack>
      {sorting.length > 0 && (
        <Tooltip title={clearLabel}>
          <ToolbarButton
            aria-label={clearLabel}
            onClick={() => apiRef.current.setSortModel([])}
          >
            <RestartAltIcon fontSize="small" />
          </ToolbarButton>
        </Tooltip>
      )}
    </Toolbar>
  )
}

export default SpecimenSortToolbar

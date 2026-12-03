import { type FC, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  type GridColDef,
  type GridRenderCellParams,
} from '@mui/x-data-grid-pro'
import Tooltip from '@mui/material/Tooltip'
import Box from '@mui/material/Box'
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom'
import { green, grey, orange, red } from '@mui/material/colors'
import { type TFunction } from 'i18next'
import { type TMetaTitle } from '../../../schema/metaTitle'
import { useMutationListQuery } from '../../../api/mutation'
import { useEditionListQuery } from '../../../api/edition'
import { useOwnerListQuery } from '../../../api/owner'
import { useSpecimenListQuery } from '../../../api/specimen'
import { type TSpecimenOverview } from '../../../schema/specimen'
import { damageTypes } from '../../../utils/constants'
import { useSpecimensOverviewStore } from '../../../slices/useSpecimensOverviewStore'
import DriveFileMoveOutlinedIcon from '@mui/icons-material/DriveFileMoveOutlined'
import VolumeStatsModalContent from '../../../components/VolumeStatsModalContent'
import ModalContainer from '../../../components/ModalContainer'
import { useLanguageCode } from '../../../hooks/useLanguageCode'
import { useMuiTableLang } from '../../../hooks/useMuiTableLang'
import { generateVolumeUrlWithParams } from '../../../utils/generateVolumeUrlWithParams'
import theme from '../../../theme'
import { useMeQuery } from '../../../api/user'
import { useFormatDate } from '../../../utils/date'
import { StripedDataGrid } from '../../volumeManagement/components/SpecimensTable'
import DuplicateVolumeButton from '../../../components/DuplicateVolumeButton'
import { useTemplateStatesQuery } from '@/api/prepareScanModal'
import { type TemplateState } from '@/components/prepare-scan-modal/schemas/templateStateSchema'
import { hasPermission } from '@/schema/user'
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
  ownerId: string
  templateState: TemplateState | undefined
  templateStateLoading: boolean
  setModalData: (row: TSpecimenOverview) => void
}> = ({ row, ownerId, templateState, templateStateLoading, setModalData }) => {
  const { t, i18n } = useTranslation()

  const { metaTitleId } = useParams()

  return row.ownerId === ownerId ? (
    <Box
      sx={{
        display: 'flex',
        gap: 1,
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
          translate: '0 2px',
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
      <Box>{getSpecimenState(row, t)}</Box>
    </Box>
  ) : undefined
}

type Props = {
  metaTitle: TMetaTitle
}

const Table: FC<Props> = ({ metaTitle }) => {
  const { t, i18n } = useTranslation()
  const { formatDate } = useFormatDate()
  const { MuiTableLocale } = useMuiTableLang()
  const navigate = useNavigate()

  const [modalData, setModalData] = useState<TSpecimenOverview | null>(null)
  const pagination = useSpecimensOverviewStore((state) => state.pagination)
  const setPagination = useSpecimensOverviewStore(
    (state) => state.setPagination
  )

  const { data: mutations } = useMutationListQuery()
  const { data: editions } = useEditionListQuery()
  const { data: owners } = useOwnerListQuery()
  const { languageCode } = useLanguageCode()

  const { data: me } = useMeQuery()

  const {
    data: specimens,
    isFetching: specimensFetching,
    isPlaceholderData,
    // isError: specimensError,
  } = useSpecimenListQuery(metaTitle.id)

  const volumeIds = useMemo(
    () =>
      [...new Set(specimens?.specimens.map(({ volumeId }) => volumeId))].sort(),
    [specimens?.specimens]
  )
  const canSeeTemplateStates = hasPermission(me, 'TEMPLATE_MANAGE')
  const { data: templateStates, isLoading: templateStatesLoading } =
    useTemplateStatesQuery(
      volumeIds,
      canSeeTemplateStates && !isPlaceholderData
    )

  const columns = useMemo<GridColDef<TSpecimenOverview>[]>(() => {
    return [
      {
        field: 'mutationId',
        headerName: t('table.mutations'),
        valueFormatter: (value) => {
          return mutations?.find((m) => m.id === value)?.name[languageCode]
        },
      },
      {
        field: 'publicationDate',
        headerName: t('table.publication_date'),
        flex: 1,
        valueFormatter: (value) => {
          return formatDate(value, { includeDayName: true })
        },
      },
      {
        field: 'name',
        headerName: t('table.name'),
      },
      {
        field: 'editionId',
        headerName: t('table.edition'),
        valueFormatter: (value) => {
          return editions?.find((m) => m.id === value)?.name[languageCode]
        },
      },
      {
        field: 'number',
        headerName: t('table.number'),
        renderCell: (params: GridRenderCellParams<TSpecimenOverview>) => {
          const { row } = params
          return row.isAttachment ? row.attachmentNumber : row.number
        },
      },
      {
        field: 'pagesCount',
        headerName: t('table.pages_count'),
      },
      ...(owners
        ? owners
            .filter((o) => specimens?.owners.includes(o.id))
            .map((o) => ({
              field: `owner${o.id}`,
              flex: 1,
              headerName: o.shorthand,
              renderCell: (params: GridRenderCellParams<TSpecimenOverview>) => {
                const { row } = params
                return (
                  <OwnersBarCodeCell
                    row={row}
                    ownerId={o.id}
                    templateState={
                      canSeeTemplateStates
                        ? templateStates?.[row.volumeId]
                        : undefined
                    }
                    templateStateLoading={templateStatesLoading}
                    setModalData={setModalData}
                  />
                )
              },
            }))
        : []),
    ]
  }, [
    t,
    owners,
    mutations,
    languageCode,
    editions,
    specimens?.owners,
    formatDate,
    canSeeTemplateStates,
    templateStates,
    templateStatesLoading,
  ])

  return (
    <>
      <StripedDataGrid
        localeText={MuiTableLocale}
        initialState={{
          pagination: {
            paginationModel: {
              pageSize: pagination.pageSize,
              page: pagination.pageIndex,
            },
          },
          density: 'compact',
        }}
        getRowClassName={(params) => {
          if (params.row.isAttachment) return 'attachment'
          return ''
        }}
        disableColumnFilter
        disableColumnSorting
        rows={specimens?.specimens || []}
        rowCount={specimens?.count || 0}
        paginationMode="server"
        loading={specimensFetching}
        onPaginationModelChange={(model) =>
          setPagination({ pageSize: model.pageSize, pageIndex: model.page })
        }
        columns={columns}
        pagination
        pageSizeOptions={[100, 1000, 5000, 10000]}
        disableRowSelectionOnClick
      />
      <ModalContainer
        autoWidth
        minWidth="30rem"
        onClose={() => {
          setModalData(null)
        }}
        closeButton={{
          callback: () => {
            setModalData(null)
          },
        }}
        acceptButton={{
          callback: () => {
            if (modalData?.volumeId) {
              navigate(
                generateVolumeUrlWithParams(
                  `/${i18n.resolvedLanguage}/${t('urls.volume_overview')}/${
                    modalData.volumeId
                  }`,
                  metaTitle.id || '',
                  modalData.id
                )
              )
            }
          },
          text: t('specimens_overview.detailed_volume_overview'),
        }}
        opened={!!modalData}
        header={`${t('specimens_overview.volume_overview_modal_link')} ${modalData?.barCode}`}
      >
        <VolumeStatsModalContent volumeId={modalData?.volumeId} />
        {me?.id && (
          <DuplicateVolumeButton
            volumeId={modalData?.volumeId}
            metaTitleId={metaTitle.id || ''}
            fullWidth
            variant="contained"
            buttonText={t('administration.duplicate_volume')}
            forceOwnerReset={
              !!me.owners &&
              !!modalData?.ownerId &&
              !me.owners.includes(modalData.ownerId)
            }
          />
        )}
      </ModalContainer>
    </>
  )
}

export default Table

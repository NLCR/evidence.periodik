import { type FC, useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  gridClasses,
  type GridColDef,
  type GridSortModel,
} from '@mui/x-data-grid-pro'
import Button from '@mui/material/Button'
import { useNavigate } from 'react-router-dom'
import { type TMetaTitle } from '../../../schema/metaTitle'
import { useMutationListQuery } from '../../../api/mutation'
import { useEditionListQuery } from '../../../api/edition'
import { useOwnerListQuery } from '../../../api/owner'
import { useSpecimenListQuery } from '../../../api/specimen'
import { type TSpecimenOverview } from '../../../schema/specimen'
import { getMutationMarkLabel } from '../../../utils/mutationMark'
import { toast } from 'react-toastify'
import { HTTPError } from 'ky'
import VolumeStatsModalContent from '../../../components/VolumeStatsModalContent'
import ModalContainer from '../../../components/ModalContainer'
import { useLanguageCode } from '../../../hooks/useLanguageCode'
import { useMuiTableLang } from '../../../hooks/useMuiTableLang'
import { generateVolumeUrlWithParams } from '../../../utils/generateVolumeUrlWithParams'
import { useMeQuery } from '../../../api/user'
import { useFormatDate } from '../../../utils/date'
import { StripedDataGrid } from '../../volumeManagement/components/SpecimensTable'
import DuplicateVolumeButton from '../../../components/DuplicateVolumeButton'
import { useVolumeTemplateStates } from './useVolumeTemplateStates'
import { hasPermission } from '@/schema/user'
import OwnerVolumesCell from './OwnerVolumesCell'
import SpecimenSortToolbar from './SpecimenSortToolbar'
import {
  useGroupedSpecimenRows,
  type GroupedRow,
} from './useGroupedSpecimenRows'

type Props = {
  metaTitle: TMetaTitle
}

const noSort: GridSortModel = []

const Table: FC<Props> = ({ metaTitle }) => {
  const { t, i18n } = useTranslation()
  const { formatDate } = useFormatDate()
  const { MuiTableLocale } = useMuiTableLang()
  const navigate = useNavigate()

  const [modalData, setModalData] = useState<TSpecimenOverview | null>(null)
  const [sortSelection, setSortSelection] = useState<{
    metaTitleId: string
    model: GridSortModel
  }>()
  const sorting =
    sortSelection?.metaTitleId === metaTitle.id
      ? sortSelection.model
      : undefined

  const { data: mutations } = useMutationListQuery()
  const { data: editions } = useEditionListQuery()
  const { data: owners } = useOwnerListQuery()
  const { languageCode } = useLanguageCode()

  const { data: me } = useMeQuery()

  const {
    pages,
    isFetching: specimensFetching,
    isFetchingNextPage,
    isError,
    isFetchNextPageError,
    isSortExpired,
    restart,
    hasNextPage,
    fetchNextPage,
  } = useSpecimenListQuery(metaTitle.id, sorting)

  const { rows, ownerIds } = useGroupedSpecimenRows(pages)

  const canSeeTemplateStates = hasPermission(me, 'TEMPLATE_MANAGE')
  const { loadTemplateStates, templateStates, loadingVolumeIds } =
    useVolumeTemplateStates()

  useEffect(() => {
    if (!canSeeTemplateStates) return
    for (const page of pages ?? []) {
      loadTemplateStates(page.specimens.map(({ volumeId }) => volumeId))
    }
  }, [canSeeTemplateStates, loadTemplateStates, pages])

  const columns: GridColDef<GroupedRow>[] = useMemo(() => {
    return [
      {
        field: 'publicationDate',
        headerName: t('table.publication_date'),
        width: 110,
        valueFormatter: (_, row) =>
          formatDate(row.publicationDate.slice(0, 10), {
            includeDayName: true,
          }),
      },
      {
        field: 'name',
        headerName: t('table.name'),
        minWidth: 170,
        flex: 1,
      },
      {
        field: 'editionId',
        headerName: t('table.edition'),
        valueFormatter: (value) => {
          return editions?.find((m) => m.id === value)?.name[languageCode]
        },
      },
      {
        field: 'mutationId',
        headerName: t('table.mutations'),
        valueFormatter: (value) => {
          return mutations?.find((m) => m.id === value)?.name[languageCode]
        },
      },
      {
        field: 'mutationMark',
        headerName: t('table.mutation_mark_short'),
        description: t('common.fields.mutation_mark'),
        width: 88,
        valueFormatter: (_, row) => getMutationMarkLabel(row.mutationMark),
      },
      {
        field: 'number',
        headerName: t('table.number'),
        width: 64,
        valueGetter: (_, row) =>
          row.isAttachment ? row.attachmentNumber : row.number,
      },
      {
        field: 'pagesCount',
        headerName: t('table.pages_count'),
        width: 78,
      },
      ...(owners
        ? owners
            .filter(
              (o) =>
                ownerIds.has(o.id) ||
                sorting?.some(({ field }) => field === `owner${o.id}`)
            )
            .map<GridColDef<GroupedRow>>((o) => ({
              field: `owner${o.id}`,
              flex: 1,
              minWidth: 150,
              headerName: o.shorthand,
              renderCell: ({ row }) => (
                <OwnerVolumesCell
                  volumes={row.volumesByOwner.get(o.id)}
                  canSeeTemplateStates={canSeeTemplateStates}
                  templateStates={templateStates}
                  loadingVolumeIds={loadingVolumeIds}
                  setModalData={setModalData}
                />
              ),
            }))
        : []),
    ]
  }, [
    t,
    owners,
    mutations,
    languageCode,
    editions,
    ownerIds,
    sorting,
    formatDate,
    templateStates,
    loadingVolumeIds,
    canSeeTemplateStates,
  ])

  const loadNextPage = () => {
    void fetchNextPage({ cancelRefetch: false }).then((result) => {
      if (
        result.isFetchNextPageError &&
        !(
          result.error instanceof HTTPError &&
          result.error.response.status === 410
        )
      ) {
        toast.error(t('common.error_occurred_somewhere'))
      }
    })
  }

  return (
    <>
      <StripedDataGrid
        localeText={MuiTableLocale}
        initialState={{ density: 'compact' }}
        sx={{
          height: 'min(75vh, 960px)',
          [`& .${gridClasses.cell}`]: { alignContent: 'center' },
        }}
        getRowClassName={(params) => {
          if (params.row.isAttachment) return 'attachment'
          return ''
        }}
        disableColumnFilter
        showToolbar
        slots={{ toolbar: SpecimenSortToolbar }}
        sortingMode="server"
        multipleColumnsSortingMode="always"
        sortModel={sorting ?? noSort}
        onSortModelChange={(model) =>
          setSortSelection({ metaTitleId: metaTitle.id, model })
        }
        rows={rows}
        getRowHeight={() => 'auto'}
        loading={specimensFetching || isFetchingNextPage}
        slotProps={{ loadingOverlay: { variant: 'linear-progress' } }}
        onRowsScrollEnd={
          hasNextPage &&
          !specimensFetching &&
          !isFetchingNextPage &&
          !isFetchNextPageError
            ? loadNextPage
            : undefined
        }
        columns={columns}
        hideFooter
        disableRowSelectionOnClick
      />
      {(isFetchNextPageError || (!!sorting?.length && isError)) &&
        !isFetchingNextPage && (
          <Button
            onClick={
              isSortExpired || isError
                ? () => {
                    void restart()
                  }
                : loadNextPage
            }
          >
            {t('common.retry_fetch')}
          </Button>
        )}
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

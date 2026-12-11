import {
  keepPreviousData,
  useInfiniteQuery,
  useMutation,
  useQuery,
} from '@tanstack/react-query'
import dayjs from 'dayjs'
import { HTTPError } from 'ky'
import { type GridSortModel } from '@mui/x-data-grid-pro'
import { useTranslation } from 'react-i18next'
import { api, queryClient } from './index'
import {
  SpecimenStateEnum,
  type TSpecimenDamageTypesFacet,
  type TSpecimenFacet,
  type TSpecimensOverview,
  type TSpecimenState,
} from '../schema/specimen'
import { useSpecimensOverviewStore } from '../slices/useSpecimensOverviewStore'

export interface TSpecimensFacets {
  names: TSpecimenFacet[]
  subNames: TSpecimenFacet[]
  mutationIds: TSpecimenFacet[]
  editionIds: TSpecimenFacet[]
  mutationMarks: TSpecimenFacet[]
  ownerIds: TSpecimenFacet[]
  damageTypes: TSpecimenDamageTypesFacet[]
}

export const useSpecimenFacetsQuery = (metaTitleId?: string) => {
  const params = useSpecimensOverviewStore((state) => state.params)
  const barCodeInput = useSpecimensOverviewStore((state) => state.barCodeInput)
  const specimenStates = useSpecimensOverviewStore(
    (state) => state.specimenStates
  )
  const calendarDate = useSpecimensOverviewStore((state) => state.calendarDate)
  const view = useSpecimensOverviewStore((state) => state.view)

  const dayJsDate = dayjs(calendarDate)

  const startOfMonth = dayJsDate.startOf('month')
  const endOfMonth = dayJsDate.endOf('month')

  const startOfMonthUTC = `${startOfMonth.year()}-${String(startOfMonth.month() + 1).padStart(2, '0')}-01T00:00:00.000Z`
  const endOfMonthUTC = `${endOfMonth.year()}-${String(endOfMonth.month() + 1).padStart(2, '0')}-${String(endOfMonth.date()).padStart(2, '0')}T23:59:59.999Z`

  return useQuery({
    queryKey: [
      'specimen',
      'facets',
      metaTitleId,
      params,
      calendarDate,
      barCodeInput,
      specimenStates,
      view,
    ],
    queryFn: () => {
      const formData = new FormData()
      formData.set(
        'facets',
        JSON.stringify({
          ...params,
          barCode: barCodeInput,
          specimenStates: [
            SpecimenStateEnum.numExists,
            SpecimenStateEnum.numMissing,
          ].map((state) => ({
            id: state,
            active: specimenStates.includes(state as TSpecimenState),
          })),
          calendarDateStart: startOfMonthUTC,
          calendarDateEnd: endOfMonthUTC,
        })
      )
      formData.set('view', view)

      return api()
        .post(`specimen/${metaTitleId}/list/facets`, {
          body: formData,
        })
        .json<TSpecimensFacets>()
    },
    placeholderData: keepPreviousData,
    enabled: !!metaTitleId,
  })
}

type SpecimenPage = { offset: number; sortToken?: string }

const firstSpecimenPage: SpecimenPage = { offset: 0 }

export const useSpecimenListQuery = (
  metaTitleId?: string,
  sorting?: GridSortModel
) => {
  const { i18n } = useTranslation()
  const params = useSpecimensOverviewStore((state) => state.params)
  const barCodeInput = useSpecimensOverviewStore((state) => state.barCodeInput)
  const specimenStates = useSpecimensOverviewStore(
    (state) => state.specimenStates
  )

  const calendarDate = useSpecimensOverviewStore((state) => state.calendarDate)
  const view = useSpecimensOverviewStore((state) => state.view)
  const sort =
    view === 'TABLE' && sorting?.length
      ? sorting.flatMap(({ field, sort: direction }) =>
          !direction
            ? []
            : field.startsWith('owner')
              ? [
                  {
                    field: 'barCode',
                    direction,
                    ownerId: field.slice('owner'.length),
                  },
                ]
              : [{ field, direction }]
        )
      : undefined

  const dayJsDate = dayjs(calendarDate)

  const startOfMonth = dayJsDate.startOf('month')
  const endOfMonth = dayJsDate.endOf('month')

  const startOfMonthUTC = `${startOfMonth.year()}-${String(startOfMonth.month() + 1).padStart(2, '0')}-01T00:00:00.000Z`
  const endOfMonthUTC = `${endOfMonth.year()}-${String(endOfMonth.month() + 1).padStart(2, '0')}-${String(endOfMonth.date()).padStart(2, '0')}T23:59:59.999Z`

  const queryKey = [
    'specimen',
    'list',
    view,
    metaTitleId,
    i18n.resolvedLanguage,
    params,
    calendarDate,
    barCodeInput,
    specimenStates,
    sort,
  ]
  const query = useInfiniteQuery({
    queryKey,
    initialPageParam: firstSpecimenPage,
    getNextPageParam: (lastPage: TSpecimensOverview, _, page) => {
      if (lastPage.sortToken) {
        return lastPage.nextOffset === undefined
          ? undefined
          : { offset: lastPage.nextOffset, sortToken: lastPage.sortToken }
      }
      const next = page.offset + lastPage.specimens.length
      return view === 'TABLE' &&
        lastPage.specimens.length &&
        next < lastPage.count
        ? { offset: next }
        : undefined
    },
    queryFn: ({ pageParam, signal }) => {
      const formData = new FormData()
      formData.set('offset', String(pageParam.offset))
      formData.set('rows', view === 'TABLE' ? '100' : '1000')
      formData.set(
        'facets',
        JSON.stringify({
          ...params,
          barCode: barCodeInput,
          specimenStates: [
            SpecimenStateEnum.numExists,
            SpecimenStateEnum.numMissing,
          ].map((state) => ({
            id: state,
            active: specimenStates.includes(state as TSpecimenState),
          })),
          calendarDateStart: startOfMonthUTC,
          calendarDateEnd: endOfMonthUTC,
        })
      )
      formData.set('view', view)
      if (sort?.length) formData.set('sorting', JSON.stringify(sort))
      if (pageParam.sortToken) formData.set('sortToken', pageParam.sortToken)

      return api()
        .post(`specimen/${metaTitleId}/list`, {
          body: formData,
          signal,
        })
        .json<TSpecimensOverview>()
    },
    placeholderData: keepPreviousData,
    enabled: !!metaTitleId,
    refetchOnWindowFocus: view !== 'TABLE',
  })

  return {
    data: query.data?.pages[0],
    pages: query.isPlaceholderData ? undefined : query.data?.pages,
    isFetching: query.isFetching && !query.isFetchingNextPage,
    isPending: query.isPending,
    isError: query.isError && !query.isFetchNextPageError,
    isPlaceholderData: query.isPlaceholderData,
    isFetchingNextPage: query.isFetchingNextPage,
    isFetchNextPageError: query.isFetchNextPageError,
    isSortExpired:
      query.error instanceof HTTPError && query.error.response.status === 410,
    restart: () => queryClient.resetQueries({ queryKey, exact: true }),
    hasNextPage: query.hasNextPage,
    fetchNextPage: query.fetchNextPage,
  }
}

export const useSpecimensStartDateForCalendar = (metaTitleId?: string) => {
  return useQuery({
    queryKey: ['specimen', 'date', metaTitleId],
    queryFn: () =>
      api().get(`specimen/${metaTitleId}/start-date`).json<number>(),
    enabled: !!metaTitleId,
  })
}

export const useGetSpecimenNamesAndSubNames = () => {
  return useQuery({
    queryKey: ['specimen', 'names'],
    queryFn: () =>
      api()
        .get(`specimen/names`)
        .json<{ names: string[]; subNames: string[] }>(),
  })
}

type TDeleteSpecimen = {
  volumeId: string
  specimenId: string
}

export const useDeleteSpecimenById = () => {
  return useMutation<void, unknown, TDeleteSpecimen>({
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    mutationFn: ({ volumeId, specimenId }) =>
      api().delete(`specimen/${specimenId}`).json<void>(),
    onSuccess: (_, editArgs) => {
      queryClient.invalidateQueries({
        queryKey: ['volume', 'detail', editArgs.volumeId],
      })
    },
  })
}

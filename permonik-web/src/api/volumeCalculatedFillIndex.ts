import { useQuery } from '@tanstack/react-query'
import { type TScanTemplateSettings } from '../components/prepare-scan-modal/schemas/schemas'
import { api } from './index'

type TCalculateFillIndexRequest = Pick<
  TScanTemplateSettings,
  'issues' | 'replacementSourcesParameters'
> & {
  replacementSourcesIds: string[]
}

export const useCalculatedFillIndexQuery = (
  volumeId: string | undefined,
  payload: TCalculateFillIndexRequest
) =>
  useQuery<number>({
    queryKey: [
      'volume-calculated-fill-index',
      volumeId,
      { ...payload.issues },
      payload.replacementSourcesParameters,
      [...payload.replacementSourcesIds],
    ],
    queryFn: () =>
      api()
        .post(`export/volume/${volumeId}/template/fill-index`, {
          json: payload,
        })
        .json<number>(),
    enabled: !!volumeId,
  })

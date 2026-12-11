import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { EditionFilterSchema } from '@/utils/mutationMark'
import {
  replacementSourceSchema,
  type TScanTemplateSettings,
} from '../components/prepare-scan-modal/schemas/schemas'
import { api } from './index'

export type TReplacementSourceCandidatesRequest = Pick<
  TScanTemplateSettings,
  'issues' | 'replacementSourcesParameters' | 'replacementSources'
>

const replacementCandidatesSchema = z.array(
  z.object({
    source: replacementSourceSchema,
    matchingSpecimens: z.number().int().nonnegative(),
    existingSpecimens: z.number().int().nonnegative(),
  })
)

const replacementVariantOptionsSchema = z.array(
  z.object({
    mutationId: z.string(),
    mutationalEditions: z.array(EditionFilterSchema),
  })
)

export const useReplacementVariantOptionsQuery = (volumeId: string) =>
  useQuery({
    queryKey: ['replacement-variant-options', volumeId],
    queryFn: () =>
      api()
        .get(`export/volume/${volumeId}/template/replacement-variants`)
        .json()
        .then((data) => replacementVariantOptionsSchema.parse(data)),
  })

export const useReplacementSourceCandidatesQuery = (
  volumeId: string,
  payload: TReplacementSourceCandidatesRequest,
  enabled = true
) =>
  useQuery({
    queryKey: [
      'replacement-source-candidates',
      volumeId,
      payload.issues,
      payload.replacementSourcesParameters,
      payload.replacementSources.map((source) => source.volumeId ?? null),
    ],
    queryFn: () =>
      api()
        .post(`export/volume/${volumeId}/template/replacement-candidates`, {
          json: payload,
        })
        .json()
        .then((data) => replacementCandidatesSchema.parse(data)),
    enabled: !!volumeId && enabled,
  })

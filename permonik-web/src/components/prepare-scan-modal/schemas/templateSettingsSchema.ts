import { z } from 'zod'
import {
  createEmptyReplacementSource,
  replacementSourceParametersSchema,
  replacementSourceSchema,
  templateIssuesSchema,
} from './commonSchemas'

export const scanTemplateSettingsSchema = z.object({
  issues: templateIssuesSchema,
  replacementSourcesParameters: replacementSourceParametersSchema,
  replacementSources: z.array(replacementSourceSchema),
  primaryVolumeFillIndex: z.number().int().min(0).max(100999),
})

export type TScanTemplateSettings = z.infer<typeof scanTemplateSettingsSchema>

export type EnabledReplacementVariants = Record<
  'mutation' | 'mutationalEdition',
  boolean
>

export const createDefaultScanSettings = (): TScanTemplateSettings => ({
  issues: {
    missingPages: true,
    damagedPages: false,
    illegiblyBound: false,
    missingSpecimen: true,
    censored: false,
    degradation: false,
  },
  replacementSourcesParameters: {
    metatitle: true,
    mutation: null,
    mutationalEdition: null,
    owner: false,
    timeOverlap: true,
  },
  replacementSources: [{ ...createEmptyReplacementSource(), priority: 1 }],
  primaryVolumeFillIndex: 0,
})

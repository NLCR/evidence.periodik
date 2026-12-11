import { z } from 'zod'
import { MutationSchema } from '@/schema/mutation'
import { EditionFilterSchema, MutationMarkSchema } from '@/utils/mutationMark'

export enum ResolutionStatus {
  UNRESOLVED = 'UNRESOLVED',
  ASSIGNED = 'ASSIGNED',
  UNREPLACEABLE = 'UNREPLACEABLE',
  WAITING_FOR_RESCAN = 'WAITING_FOR_RESCAN',
}

export const templateIssuesSchema = z.object({
  missingPages: z.boolean(),
  damagedPages: z.boolean(),
  illegiblyBound: z.boolean(),
  missingSpecimen: z.boolean(),
  censored: z.boolean(),
  degradation: z.boolean(),
})

export type TTemplateIssues = z.infer<typeof templateIssuesSchema>

export const replacementSourceParametersSchema = z.object({
  metatitle: z.boolean(),
  mutation: MutationSchema.pick({ id: true }).nullable(),
  mutationalEdition: EditionFilterSchema.nullable(),
  owner: z.boolean(),
  timeOverlap: z.boolean(),
})

export type TReplacementSourceParameters = z.infer<
  typeof replacementSourceParametersSchema
>

export const TemplateSpecimenSchema = z.object({
  id: z.string(),
  number: z.string().nullish(),
  attachmentNumber: z.string().nullish(),
  name: z.string().nullish(),
  publicationDate: z.string().nullish(),
  mutationId: z.string().nullish(),
  mutationMark: MutationMarkSchema.nullable(),
  isAttachment: z.boolean(),
  numExists: z.boolean(),
  numMissing: z.boolean(),
})

export type TTemplateSpecimen = z.infer<typeof TemplateSpecimenSchema>

export const replacementSourceSchema = z.object({
  volumeId: z.string().nullish(),
  priority: z.number().int().positive().nullish(),
  signature: z.string().nullish(),
  owner: z.string().nullish(),
  barcode: z.string().nullish(),
  mutation: z.string().nullish(),
  mutationEdition: z.string().nullish(),
  dependentFillIndex: z.number().nullish(),
})

export const mainReplacementSchema = z.object({
  volume: replacementSourceSchema,
  sourceSpecimen: TemplateSpecimenSchema.nullish(),
  pages: z.array(z.number().int().positive()),
  status: z.enum(ResolutionStatus),
})

export const replacementSchema = mainReplacementSchema.extend({
  locked: z.boolean(),
  visible: z.boolean(),
})

export type TReplacementSource = z.infer<typeof replacementSourceSchema>

export type TMainReplacement = z.infer<typeof mainReplacementSchema>

export type TReplacement = z.infer<typeof replacementSchema>

export const createEmptyReplacementSource = (): TReplacementSource => ({
  volumeId: undefined,
  priority: undefined,
  barcode: '',
  mutation: '',
  mutationEdition: '',
  dependentFillIndex: undefined,
  owner: '',
  signature: '',
})

export const createEmptyMainReplacement = (): TMainReplacement => ({
  volume: createEmptyReplacementSource(),
  pages: [],
  status: ResolutionStatus.UNRESOLVED,
})

export const createEmptyReplacement = (): TReplacement => ({
  ...createEmptyMainReplacement(),
  locked: false,
  visible: true,
})

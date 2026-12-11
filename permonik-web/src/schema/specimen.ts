import { z } from 'zod'
import { AuditableSchema } from './common'
import { MutationMarkSchema } from '@/utils/mutationMark'

export const SpecimenDamageTypesSchema = z.enum([
  'OK', // overeno
  'ChCC', // chybí číslo
  'ChS', // chybí strany
  'PP', // poškozený dokument
  'Deg', // degradace
  'ChPag', // chybna paginace
  'ChCis', // chybné číslování
  'ChSv', // chybně svázáno
  'Cz', // cenzurováno
  'NS', // nečitelně svázáno
  'CzV', // cenzurní výtisk
  'ChDatum', // chybné datum
])

export const SpecimensPublicationDaysSchema = z.object({
  publicationDayMin: z.string().nullable(),
  publicationDayMax: z.string().nullable(),
})

export const SpecimenDamageTypesFacet = z.object({
  name: SpecimenDamageTypesSchema,
  count: z.number(),
})

// TODO: kontrolovat, že když číslo chybí, tak že má vyplněné nějaké number, třeba 1, 2 ,3 atd, aby to nebylo prázdné
export const SpecimenSchema = AuditableSchema.extend({
  id: z.string().length(36),
  volumeId: z.string().length(36),
  numExists: z.boolean(),
  numMissing: z.boolean(),
  damageTypes: SpecimenDamageTypesSchema.array(),
  damagedPages: z.number().array(),
  missingPages: z.number().array(),
  note: z.string(),
  name: z.string(),
  subName: z.string(),
  editionId: z.string().length(36),
  mutationId: z.string().length(36),
  mutationMark: MutationMarkSchema,
  publicationDate: z.string().min(1),
  number: z.string(),
  attachmentNumber: z.string(),
  pagesCount: z.number(),
  isAttachment: z.boolean(),
})

const SpecimenOverviewSchema = z.object({
  id: z.string().length(36),
  groupKey: z.string(),
  volumeId: z.string().length(36),
  barCode: z.string(),
  ownerId: z.string().length(36),
  damageTypes: SpecimenDamageTypesSchema.array(),
  name: z.string(),
  subName: z.string(),
  editionId: z.string().length(36),
  mutationId: z.string().length(36),
  mutationMark: MutationMarkSchema,
  publicationDate: z.string().min(1),
  number: z.string(),
  attachmentNumber: z.string(),
  pagesCount: z.number(),
  isAttachment: z.boolean(),
})

export const EditableSpecimenSchema = SpecimenSchema.extend({
  duplicated: z.boolean().optional(),
})

export const SpecimenFacetSchema = z.object({
  name: z.string(),
  count: z.number(),
})

export const SpecimensOverviewSchema = z.object({
  specimens: SpecimenOverviewSchema.array(),
  publicationDayMin: z.string().nullable(),
  publicationDayMax: z.string().nullable(),
  count: z.number(),
  owners: z.string().array(),
  sortToken: z.uuid().optional(),
  nextOffset: z.number().int().positive().optional(),
})

export enum SpecimenStateEnum {
  numExists = 'NUM_EXISTS',
  numMissing = 'NUM_MISSING',
}

export const SpecimenStateEnumSchema = z.enum([
  SpecimenStateEnum.numExists,
  SpecimenStateEnum.numMissing,
])

export type TSpecimenDamageTypes = z.infer<typeof SpecimenDamageTypesSchema>
export type TSpecimen = z.infer<typeof SpecimenSchema>
export type TSpecimenOverview = z.infer<typeof SpecimenOverviewSchema>
export type TEditableSpecimen = z.infer<typeof EditableSpecimenSchema>
export type TSpecimenFacet = z.infer<typeof SpecimenFacetSchema>
export type TSpecimenState = z.infer<typeof SpecimenStateEnumSchema>
export type TSpecimenDamageTypesFacet = z.infer<typeof SpecimenDamageTypesFacet>
export type TSpecimensPublicationDays = z.infer<
  typeof SpecimensPublicationDaysSchema
>
export type TSpecimensOverview = z.infer<typeof SpecimensOverviewSchema>

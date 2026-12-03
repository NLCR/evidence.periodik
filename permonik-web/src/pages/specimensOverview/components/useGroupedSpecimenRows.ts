import { useState } from 'react'
import type { TSpecimenOverview, TSpecimensOverview } from '@/schema/specimen'
import { getMutationMarkLabel } from '@/utils/mutationMark'

export type GroupedRow = TSpecimenOverview & {
  volumesByOwner: Map<string, Map<string, TSpecimenOverview>>
}

type GroupedSpecimens = {
  pages: readonly TSpecimensOverview[]
  rowsByKey: Map<string, GroupedRow>
  rows: GroupedRow[]
  ownerIds: Set<string>
}

const emptyPages: readonly TSpecimensOverview[] = []

const getSpecimenRowKey = (specimen: TSpecimenOverview) =>
  JSON.stringify([
    specimen.publicationDate.slice(0, 10),
    specimen.mutationId,
    specimen.name,
    specimen.editionId,
    getMutationMarkLabel(specimen.mutationMark),
    specimen.isAttachment,
    specimen.isAttachment ? specimen.attachmentNumber : specimen.number,
    specimen.pagesCount,
  ])

const groupSpecimens = (
  pages: readonly TSpecimensOverview[],
  previous?: GroupedSpecimens
): GroupedSpecimens => {
  const rowsByKey = new Map(previous?.rowsByKey)
  const ownerIds = new Set(previous?.ownerIds)

  for (const page of pages.slice(previous?.pages.length ?? 0)) {
    for (const specimen of page.specimens) {
      const { ownerId, volumeId } = specimen
      const key = getSpecimenRowKey(specimen)
      let row = rowsByKey.get(key)
      let volumes = row?.volumesByOwner.get(ownerId)
      if (volumes?.has(volumeId)) continue

      // Copy shared maps before writing so unchanged rows keep their identity.
      const previousRow = previous?.rowsByKey.get(key)
      if (!row || row === previousRow) {
        row = {
          ...(row ?? specimen),
          id: key,
          volumesByOwner: new Map(row?.volumesByOwner),
        }
        rowsByKey.set(key, row)
      }
      if (!volumes || volumes === previousRow?.volumesByOwner.get(ownerId)) {
        volumes = new Map(volumes)
        row.volumesByOwner.set(ownerId, volumes)
      }
      volumes.set(volumeId, specimen)
      ownerIds.add(ownerId)
    }
  }

  return { pages, rowsByKey, rows: [...rowsByKey.values()], ownerIds }
}

export const useGroupedSpecimenRows = (
  pages: readonly TSpecimensOverview[] = emptyPages
) => {
  const [grouped, setGrouped] = useState(() => groupSpecimens(pages))
  if (grouped.pages === pages) return grouped

  const canAppend = grouped.pages.every((page, index) => page === pages[index])
  const next = groupSpecimens(pages, canAppend ? grouped : undefined)
  setGrouped(next)
  return next
}

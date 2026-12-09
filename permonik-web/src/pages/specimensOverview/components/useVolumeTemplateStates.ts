import { useMutation } from '@tanstack/react-query'
import { useCallback, useRef, useState } from 'react'
import { api } from '@/api'
import type { TemplateState } from '@/components/prepare-scan-modal/schemas/templateStateSchema'

// Null means the volume has no active template.
type VolumeStates = Map<string, TemplateState | null>
const emptyStates: VolumeStates = new Map()

export const useVolumeTemplateStates = () => {
  const states = useRef<VolumeStates>(new Map())
  const [templateStates, setTemplateStates] = useState(emptyStates)
  const [loadingVolumeIds, setLoadingVolumeIds] = useState<string[]>([])

  const { mutate } = useMutation({
    gcTime: 0,
    mutationFn: (volumeIds: string[]) =>
      api()
        .post('export/template-states', { json: { volumeIds } })
        .json<Partial<Record<string, TemplateState>>>(),
    onSuccess: (result, ids) => {
      for (const id of ids) states.current.set(id, result[id] ?? null)
      setTemplateStates(new Map(states.current))
    },
    onSettled: () => {
      setLoadingVolumeIds([])
    },
  })

  const loadTemplateStates = useCallback(
    (volumeIds: string[]) => {
      const missing: string[] = []
      for (const id of new Set(volumeIds)) {
        if (!states.current.has(id)) missing.push(id)
      }
      if (!missing.length) return

      setLoadingVolumeIds(missing)
      mutate(missing)
    },
    [mutate]
  )

  return { loadTemplateStates, templateStates, loadingVolumeIds }
}

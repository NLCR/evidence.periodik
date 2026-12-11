package cz.incad.nkp.inprove.permonikidentitygateway.realtime

import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VolumePresenceTest {
    @Test
    fun countsOnlyOneParticipantAndKeepsEditingWhileAnotherTabIsViewing() {
        val viewer = VolumeParticipant(UUID.randomUUID(), "Alice", PresenceMode.VIEWING)
        val editor = viewer.copy(mode = PresenceMode.EDITING)
        val other = VolumeParticipant(UUID.randomUUID(), "Bob", PresenceMode.VIEWING)

        assertEquals(listOf(editor, other), aggregateParticipants(listOf(other, viewer, editor)))
        assertEquals(listOf(viewer, other), aggregateParticipants(listOf(other, viewer)))
    }
}

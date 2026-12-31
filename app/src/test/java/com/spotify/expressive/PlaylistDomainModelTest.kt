package com.spotify.expressive

import com.spotify.expressive.domain.model.Playlist
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistDomainModelTest {

    @Test
    fun isEditableBy_checksOwnerIdCollaborativeAndDisplayNameFallback() {
        val own = Playlist(
            id = "p1",
            uri = "spotify:playlist:p1",
            name = "My Mix",
            description = null,
            imageUrl = null,
            ownerName = "Alice",
            trackCount = 10,
            ownerId = "User_123",
        )
        assertTrue(own.isEditableBy("user_123", "Other"))
        assertFalse(own.isEditableBy("other_user", "Alice"))

        val collab = own.copy(collaborative = true, ownerId = "someone_else")
        assertTrue(collab.isEditableBy("me", "Me"))

        val nameOnly = own.copy(ownerId = null, ownerName = "Alice")
        assertTrue(nameOnly.isEditableBy("u1", "alice"))
        assertFalse(nameOnly.isEditableBy("u1", "Bob"))
    }
}

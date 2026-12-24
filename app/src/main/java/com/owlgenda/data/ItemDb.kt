package com.owlgenda.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Everything the user saves is one of these. The backup file and the account use the same records.
 * @param sentAt the version the account already has. Anything newer still has to be sent.
 */
@Entity(tableName = "items", primaryKeys = ["kind", "id"])
data class Item(
    val kind: String,
    val id: String,
    val data: String,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val sentAt: Long = 0,
)

/** The event this phone made for an assignment. @param pushed what the event said when it was last written. */
@Entity(tableName = "event_links")
data class EventLink(@PrimaryKey val assignmentId: String, val eventId: Long, val pushed: String)

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE deleted = 0")
    fun watch(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE deleted = 0")
    suspend fun all(): List<Item>

    @Query("SELECT * FROM items WHERE kind = :kind AND id = :id")
    suspend fun find(kind: String, id: String): Item?

    @Upsert
    suspend fun put(items: List<Item>)

    @Query("SELECT * FROM items WHERE updatedAt > sentAt")
    suspend fun unsent(): List<Item>

    @Query("UPDATE items SET sentAt = :version WHERE kind = :kind AND id = :id")
    suspend fun markSent(kind: String, id: String, version: Long)

    @Query("UPDATE items SET sentAt = 0")
    suspend fun forgetSent()

    /** Makes the settings here the oldest there are, so the ones in an account win. */
    @Query("UPDATE items SET updatedAt = 1 WHERE kind = 'settings'")
    suspend fun yieldSettings()

    @Query("DELETE FROM items WHERE deleted = 1")
    suspend fun forgetDeleted()

    @Query("DELETE FROM items")
    suspend fun clear()

    @Query("SELECT * FROM event_links")
    suspend fun links(): List<EventLink>

    @Upsert
    suspend fun putLink(link: EventLink)

    @Query("DELETE FROM event_links WHERE assignmentId = :id")
    suspend fun removeLink(id: String)

    @Query("DELETE FROM event_links")
    suspend fun clearLinks()
}

@Database(entities = [Item::class, EventLink::class], version = 1)
abstract class ItemDb : RoomDatabase() {
    abstract fun dao(): ItemDao
}

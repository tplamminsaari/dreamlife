package com.dreamlife.app.repository

import com.dreamlife.app.local.dao.BoardItemDao
import com.dreamlife.app.local.entity.BoardItem
import kotlinx.coroutines.flow.Flow

class BoardRepository(private val dao: BoardItemDao) {

    fun getAllItems(): Flow<List<BoardItem>> = dao.getAll()

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    suspend fun getAllItemsSnapshot(): List<BoardItem> = dao.getAllSnapshot()

    suspend fun getItemById(id: String): BoardItem? = dao.getById(id)

    suspend fun upsertItem(item: BoardItem) = dao.upsert(item)

    suspend fun upsertItems(items: List<BoardItem>) = dao.upsertAll(items)

    suspend fun updateItem(item: BoardItem) = dao.update(item)

    suspend fun deleteItem(item: BoardItem) = dao.delete(item)

    suspend fun deleteItemById(id: String) = dao.deleteById(id)

    suspend fun deleteAllItems() = dao.deleteAll()
}

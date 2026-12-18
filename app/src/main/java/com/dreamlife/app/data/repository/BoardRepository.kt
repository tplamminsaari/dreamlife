package com.dreamlife.app.data.repository

import com.dreamlife.app.data.local.dao.BoardItemDao
import com.dreamlife.app.data.local.entity.BoardItem
import kotlinx.coroutines.flow.Flow

class BoardRepository(private val dao: BoardItemDao) {

    fun getAllItems(): Flow<List<BoardItem>> = dao.getAll()

    suspend fun getItemById(id: String): BoardItem? = dao.getById(id)

    suspend fun insertItem(item: BoardItem) = dao.insert(item)

    suspend fun insertItems(items: List<BoardItem>) = dao.insertAll(items)

    suspend fun updateItem(item: BoardItem) = dao.update(item)

    suspend fun deleteItem(item: BoardItem) = dao.delete(item)

    suspend fun deleteItemById(id: String) = dao.deleteById(id)

    suspend fun deleteAllItems() = dao.deleteAll()
}

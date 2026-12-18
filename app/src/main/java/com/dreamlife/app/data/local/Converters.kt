package com.dreamlife.app.data.local

import androidx.room.TypeConverter
import com.dreamlife.app.data.local.entity.BoardItemType

class Converters {
    @TypeConverter
    fun fromBoardItemType(type: BoardItemType): String = type.name

    @TypeConverter
    fun toBoardItemType(value: String): BoardItemType = BoardItemType.valueOf(value)
}

package com.tuapp.ssoma.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Entity(tableName = "trabajadores", indices = [Index(value = ["codigo"], unique = true)])
data class TrabajadorEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    @ColumnInfo(name = "nombre")
    val nombre: String,

    /** DNI o código interno. */
    @ColumnInfo(name = "codigo")
    val codigo: String,

    @ColumnInfo(name = "cargo")
    val cargo: String = "",

    @ColumnInfo(name = "fecha_registro")
    val fechaRegistro: String
)

/** Descriptor facial SFace (128 floats). Se guarda solo el descriptor, no la foto. */
@Entity(
    tableName = "rostros",
    foreignKeys = [ForeignKey(
        entity = TrabajadorEntity::class,
        parentColumns = ["id"],
        childColumns = ["trabajador_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("trabajador_id")]
)
class RostroEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    @ColumnInfo(name = "trabajador_id")
    val trabajadorId: Int,

    @ColumnInfo(name = "embedding", typeAffinity = ColumnInfo.BLOB)
    val embedding: ByteArray
)

fun FloatArray.aBytes(): ByteArray {
    val buffer = ByteBuffer.allocate(size * 4).order(ByteOrder.LITTLE_ENDIAN)
    forEach { buffer.putFloat(it) }
    return buffer.array()
}

fun ByteArray.aFloats(): FloatArray {
    val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(size / 4) { buffer.getFloat() }
}

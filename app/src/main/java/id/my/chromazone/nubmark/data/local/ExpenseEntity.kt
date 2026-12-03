package id.my.chromazone.nubmark.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = KitEntity::class,
            parentColumns = ["id"],
            childColumns = ["kitId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("kitId")],
)
internal data class ExpenseEntity(
    @PrimaryKey val id: UUID,
    val kitId: UUID?,
    val category: ExpenseCategory,
    val amount: Long,
    val date: Long,
    val shop: String? = null,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

internal enum class ExpenseCategory { KIT, PAINT, TOOL, OTHER }

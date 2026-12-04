package com.daniellucas.dlnotes.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(
    tableName = "notes",
    indices = [
        Index(name = "idx_notes_workspace_deleted", value = ["workspace", "deletedAt"]),
        Index(name = "idx_notes_folder", value = ["folderId"]),
    ]
)
data class Note(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    /** Conteúdo em HTML (texto rico). */
    val content: String = "",
    /** Versão em texto puro, usada em busca e pré-visualização. */
    val plain: String = "",
    /** Modelo de papel (PaperTemplate.name). */
    val paper: String = "BLANK",
    /** Traços de caneta / S Pen serializados em JSON. */
    val strokes: String = "",
    /** Anexos (PDF, imagens, áudios, checklists) serializados em JSON. */
    val attachments: String = "",
    val folderId: String? = null,
    /** Hashtags separadas por espaço, extraídas do conteúdo. */
    val tags: String = "",
    val pinned: Boolean = false,
    val color: Int = 0,
    /** Capa do caderno/nota (0 = padrão página 1; 1..8 = pré-definida; -1 = personalizada/imagem). */
    val cover: Int = 0,
    /** Caminho da imagem de capa ou especificação "custom:#top,#bottom,#spine". */
    val coverImage: String = "",
    /** Nota bloqueada por biometria/PIN do dispositivo. */
    val isLocked: Boolean = false,
    /** Índices (0-based) de páginas favoritadas/marcadas, separados por vírgula. */
    val bookmarkedPages: String = "",
    /** Tipo do documento: "NOTE" ou "MINDMAP". */
    val docType: String = "NOTE",
    /** Estrutura JSON completa do mapa mental quando docType == "MINDMAP". */
    val mindMapData: String = "",
    /** Perfil / Workspace a que esta nota pertence (ex: "Pessoal", "Estudos", "Trabalho"). */
    val workspace: String = "Pessoal",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** null = ativa; preenchido = na lixeira. */
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "folders",
    indices = [
        Index(name = "idx_folders_workspace_deleted", value = ["workspace", "deletedAt"]),
        Index(name = "idx_folders_parent", value = ["parentId"]),
    ]
)
data class Folder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val color: Int = 0,
    val parentId: String? = null,
    val workspace: String = "Pessoal",
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Dao
interface NoteDao {
    @Query(
        """SELECT * FROM notes WHERE deletedAt IS NULL
           AND (:folderId IS NULL OR folderId = :folderId)
           AND (:q = '' OR title LIKE '%' || :q || '%' OR plain LIKE '%' || :q || '%' OR tags LIKE '%' || :q || '%')
           ORDER BY CASE WHEN :pinTop THEN pinned ELSE 0 END DESC,
             CASE WHEN :sort = 'TITLE' THEN title END COLLATE NOCASE ASC,
             CASE WHEN :sort = 'CREATED' THEN createdAt END DESC,
             updatedAt DESC"""
    )
    fun observe(folderId: String?, q: String, sort: String, pinTop: Boolean): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE deletedAt IS NOT NULL AND deletedAt > 0 ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: String): Note?

    @Query("SELECT * FROM notes")
    suspend fun all(): List<Note>

    @Upsert suspend fun upsert(note: Note)
    @Delete suspend fun delete(note: Note)

    @Query("UPDATE notes SET deletedAt = -1, updatedAt = :now WHERE deletedAt IS NOT NULL AND deletedAt > 0 AND deletedAt < :before")
    suspend fun purgeTrash(before: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE notes SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolder(folderId: String)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE deletedAt IS NULL ORDER BY name") fun observe(): Flow<List<Folder>>
    @Query("SELECT * FROM folders WHERE deletedAt IS NOT NULL AND deletedAt > 0 ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<Folder>>
    @Query("SELECT * FROM folders") suspend fun all(): List<Folder>
    @Upsert suspend fun upsert(folder: Folder)
    @Delete suspend fun delete(folder: Folder)
    @Query("UPDATE folders SET deletedAt = -1, updatedAt = :now WHERE deletedAt IS NOT NULL AND deletedAt > 0 AND deletedAt < :before")
    suspend fun purgeTrash(before: Long, now: Long = System.currentTimeMillis())
}

@Database(entities = [Note::class, Folder::class], version = 11, exportSchema = false)
abstract class NotesDb : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun folders(): FolderDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN strokes TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE folders ADD COLUMN parentId TEXT")
            }
        }
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE folders ADD COLUMN deletedAt INTEGER")
            }
        }
        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN attachments TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN cover INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN coverImage TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notes ADD COLUMN bookmarkedPages TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN docType TEXT NOT NULL DEFAULT 'NOTE'")
                db.execSQL("ALTER TABLE notes ADD COLUMN mindMapData TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN workspace TEXT NOT NULL DEFAULT 'Pessoal'")
                db.execSQL("ALTER TABLE folders ADD COLUMN workspace TEXT NOT NULL DEFAULT 'Pessoal'")
            }
        }
        private val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_notes_workspace_deleted` ON `notes` (`workspace`, `deletedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_notes_folder` ON `notes` (`folderId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_folders_workspace_deleted` ON `folders` (`workspace`, `deletedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_folders_parent` ON `folders` (`parentId`)")
            }
        }

        @Volatile private var instance: NotesDb? = null
        fun get(ctx: Context): NotesDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, NotesDb::class.java, "dlnotes.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11).build().also { instance = it }
        }
    }
}

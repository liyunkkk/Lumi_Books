package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import io.legado.app.data.entities.BookChapter
import kotlinx.coroutines.flow.Flow

@Dao
interface BookChapterDao {

    @Query("select * from chapters where bookUrl = :bookUrl order by `index`")
    fun getChapterList(bookUrl: String): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl order by `index`")
    fun getChapterListFlow(bookUrl: String): Flow<List<BookChapter>>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` >= :start and `index` <= :end order by `index`")
    fun getChapterList(bookUrl: String, start: Int, end: Int): List<BookChapter>

    @Query("select * from chapters where bookUrl = :bookUrl and `index` = :index")
    fun getChapter(bookUrl: String, index: Int): BookChapter?

    @Query("select * from chapters where bookUrl = :bookUrl and `title` = :title")
    fun getChapter(bookUrl: String, title: String): BookChapter?

    @Query("select count(url) from chapters where bookUrl = :bookUrl")
    fun getChapterCount(bookUrl: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg bookChapter: BookChapter)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(bookChapters: List<BookChapter>)

    @Update
    fun update(vararg bookChapter: BookChapter)

    @Delete
    fun delete(vararg bookChapter: BookChapter)

    @Query("delete from chapters where bookUrl = :bookUrl")
    fun delByBook(bookUrl: String)

    /** Keep the old directory intact if inserting its replacement fails. */
    @Transaction
    fun replaceForBook(bookUrl: String, chapters: List<BookChapter>) {
        require(chapters.isNotEmpty()) { "书源未返回有效目录" }
        require(chapters.all { it.bookUrl == bookUrl }) { "目录与书籍不匹配" }
        delByBook(bookUrl)
        insert(chapters)
    }

    @Query("update chapters set wordCount = :wordCount where bookUrl = :bookUrl and url = :url")
    fun upWordCount(bookUrl: String, url: String, wordCount: String)
}
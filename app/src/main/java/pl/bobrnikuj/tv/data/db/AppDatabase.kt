package pl.bobrnikuj.tv.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DownloadEntity::class,
        SeriesMetaEntity::class,
        MovieMetaEntity::class,
        PlaybackStateEntity::class,
        EpisodeMetaEntity::class,
        MatchOverrideEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun seriesMetaDao(): SeriesMetaDao
    abstract fun movieMetaDao(): MovieMetaDao
    abstract fun playbackStateDao(): PlaybackStateDao
    abstract fun episodeMetaDao(): EpisodeMetaDao
    abstract fun matchOverrideDao(): MatchOverrideDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "bobrnikuj.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}

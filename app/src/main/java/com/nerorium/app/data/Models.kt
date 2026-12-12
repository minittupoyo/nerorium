package com.nerorium.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Song(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val coverArt: String? = null,
    val duration: Int = 0,
    val track: Int = 0,
)

@Serializable
data class Album(
    val id: String,
    val name: String,
    val artist: String? = null,
    val coverArt: String? = null,
    val songCount: Int = 0,
    val year: Int = 0,
    val song: List<Song> = emptyList(),
)

@Serializable
data class Artist(
    val id: String,
    val name: String,
    val coverArt: String? = null,
    val albumCount: Int = 0,
    val album: List<Album> = emptyList(),
)

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val coverArt: String? = null,
    val songCount: Int = 0,
    val entry: List<Song> = emptyList(),
)

@Serializable
data class SearchResult(
    val artist: List<Artist> = emptyList(),
    val album: List<Album> = emptyList(),
    val song: List<Song> = emptyList(),
)

@Serializable
internal data class Envelope(@SerialName("subsonic-response") val response: Response)

@Serializable
internal data class ApiError(val code: Int = 0, val message: String = "")

@Serializable
internal data class AlbumList(val album: List<Album> = emptyList())

@Serializable
internal data class ArtistIndex(val artist: List<Artist> = emptyList())

@Serializable
internal data class Artists(val index: List<ArtistIndex> = emptyList())

@Serializable
internal data class Playlists(val playlist: List<Playlist> = emptyList())

@Serializable
internal data class Response(
    val status: String,
    val error: ApiError? = null,
    val albumList2: AlbumList? = null,
    val artists: Artists? = null,
    val artist: Artist? = null,
    val album: Album? = null,
    val playlists: Playlists? = null,
    val playlist: Playlist? = null,
    val searchResult3: SearchResult? = null,
    val starred2: SearchResult? = null,
)

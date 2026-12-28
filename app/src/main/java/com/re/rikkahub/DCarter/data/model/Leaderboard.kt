/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.data.model

data class LeaderboardModel(
    val rank: Int,
    val model: String,
    val score: Int,
    val organization: String,
    val link: String,
)

data class Leaderboard(
    val text: List<LeaderboardModel>,
    val vision: List<LeaderboardModel>,
)

package com.ptichka.client

import com.ptichka.client.data.FxTwitterFallback
import com.ptichka.client.data.XGraphQlParser
import com.ptichka.client.model.MediaType
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.ui.state.PtichkaViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XGraphQlParserTest {

    @Test
    fun parsesHomeTimelineWithVideoAndQuotedTweet() {
        val sampleGraphQl = """
            {
              "data": {
                "home": {
                  "home_timeline_urt": {
                    "instructions": [
                      {
                        "type": "TimelineAddEntries",
                        "entries": [
                          {
                            "entryId": "tweet-1870001",
                            "content": {
                              "itemContent": {
                                "tweet_results": {
                                  "result": {
                                    "__typename": "Tweet",
                                    "rest_id": "1870001",
                                    "core": {
                                      "user_results": {
                                        "result": {
                                          "rest_id": "42",
                                          "is_blue_verified": true,
                                          "legacy": {
                                            "name": "Ada Lovelace",
                                            "screen_name": "ada_dev",
                                            "profile_image_url_https": "https://pbs.twimg.com/profile_images/1/pic_normal.jpg"
                                          }
                                        }
                                      }
                                    },
                                    "views": { "count": "12500" },
                                    "legacy": {
                                      "id_str": "1870001",
                                      "full_text": "Check out this expressive clip! https://t.co/vid123 https://t.co/qt456",
                                      "created_at": "Mon Dec 28 10:00:00 +0000 2026",
                                      "favorite_count": 321,
                                      "retweet_count": 45,
                                      "reply_count": 12,
                                      "quote_count": 9,
                                      "favorited": true,
                                      "retweeted": false,
                                      "entities": {
                                        "urls": [
                                          {
                                            "url": "https://t.co/qt456",
                                            "expanded_url": "https://x.com/materialdesign/status/999000",
                                            "display_url": "x.com/materialdesign..."
                                          }
                                        ]
                                      },
                                      "extended_entities": {
                                        "media": [
                                          {
                                            "id_str": "m99",
                                            "type": "video",
                                            "url": "https://t.co/vid123",
                                            "media_url_https": "https://pbs.twimg.com/ext_tw_video_thumb/99/img/thumb.jpg",
                                            "original_info": { "width": 1280, "height": 720 },
                                            "video_info": {
                                              "duration_millis": 14500,
                                              "variants": [
                                                { "content_type": "application/x-mpegURL", "url": "https://video.twimg.com/pl.m3u8" },
                                                { "bitrate": 432000, "content_type": "video/mp4", "url": "https://video.twimg.com/low.mp4" },
                                                { "bitrate": 2176000, "content_type": "video/mp4", "url": "https://video.twimg.com/hd.mp4" }
                                              ]
                                            }
                                          }
                                        ]
                                      }
                                    },
                                    "quoted_status_result": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "999000",
                                        "core": {
                                          "user_results": {
                                            "result": {
                                              "legacy": {
                                                "name": "Material Design",
                                                "screen_name": "materialdesign"
                                              }
                                            }
                                          }
                                        },
                                        "legacy": {
                                          "id_str": "999000",
                                          "full_text": "Spring physics everywhere!",
                                          "created_at": "Mon Dec 28 08:00:00 +0000 2026"
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val tweets = XGraphQlParser.parseTweetsFromGraphQl(sampleGraphQl)
        assertEquals(1, tweets.size)

        val t = tweets.first()
        assertEquals("1870001", t.id)
        assertEquals("Ada Lovelace", t.author.name)
        assertEquals("ada_dev", t.author.handle)
        assertTrue(t.author.avatarUrl.contains("_400x400."))
        assertEquals("Check out this expressive clip!", t.text)
        assertEquals(321, t.likeCount)
        assertTrue(t.isLiked)
        assertEquals(12500L, t.viewCount)

        assertEquals(1, t.media.size)
        val vid = t.media.first()
        assertEquals(MediaType.VIDEO, vid.type)
        assertEquals("https://video.twimg.com/hd.mp4", vid.mediaUrl)
        assertEquals("https://video.twimg.com/pl.m3u8", vid.hlsUrl)
        assertEquals(14500L, vid.durationMs)

        val qt = t.quotedTweet
        assertNotNull(qt)
        assertEquals("999000", qt!!.id)
        assertEquals("materialdesign", qt.author.handle)
        assertEquals("Spring physics everywhere!", qt.text)
    }

    @Test
    fun parsesDomFallbackTweets() {
        val domJson = """
            [
              {
                "id": "555111",
                "name": "Jane Doe",
                "handle": "@janedoe",
                "text": "Hello from DOM fallback",
                "likeCount": 18,
                "isLiked": true,
                "media": [
                  { "type": "photo", "url": "https://pbs.twimg.com/media/abc.jpg" }
                ]
              }
            ]
        """.trimIndent()

        val tweets = XGraphQlParser.parseDomFallbackTweets(domJson)
        assertEquals(1, tweets.size)
        assertEquals("555111", tweets[0].id)
        assertEquals("janedoe", tweets[0].author.handle)
        assertEquals(18, tweets[0].likeCount)
        assertTrue(tweets[0].isLiked)
        assertEquals(1, tweets[0].media.size)
    }

    @Test
    fun filtersBlankGhostTweetsAndPromotedEntries() {
        val noisyGraphQl = """
            {
              "data": {
                "home": {
                  "home_timeline_urt": {
                    "instructions": [
                      {
                        "type": "TimelineAddEntries",
                        "entries": [
                          {
                            "entryId": "promoted-tweet-999",
                            "content": {
                              "itemContent": {
                                "tweet_results": {
                                  "result": {
                                    "__typename": "Tweet",
                                    "rest_id": "999",
                                    "core": { "user_results": { "result": { "legacy": { "name": "Ad", "screen_name": "ad_brand" } } } },
                                    "legacy": { "id_str": "999", "full_text": "Buy now!" }
                                  }
                                }
                              }
                            }
                          },
                          {
                            "entryId": "tweet-empty-1",
                            "content": {
                              "itemContent": {
                                "tweet_results": {
                                  "result": {
                                    "__typename": "Tweet",
                                    "rest_id": "777",
                                    "core": { "user_results": { "result": { "legacy": { "name": "Ghost User", "screen_name": "ghost" } } } },
                                    "legacy": { "id_str": "777", "full_text": "   " }
                                  }
                                }
                              }
                            }
                          },
                          {
                            "entryId": "tweet-real-2",
                            "content": {
                              "itemContent": {
                                "tweet_results": {
                                  "result": {
                                    "__typename": "Tweet",
                                    "rest_id": "888",
                                    "core": { "user_results": { "result": { "legacy": { "name": "Real User", "screen_name": "realuser" } } } },
                                    "legacy": { "id_str": "888", "full_text": "Actual organic post" }
                                  }
                                }
                              }
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = XGraphQlParser.parseTweetsFromGraphQl(noisyGraphQl)
        assertEquals(1, parsed.size)
        assertEquals("888", parsed[0].id)
        assertEquals("Actual organic post", parsed[0].text)
    }

    @Test
    fun keepsOnlyRootTweetFromHomeConversationModules() {
        val convJson = """
            {
              "data": {
                "home": {
                  "home_timeline_urt": {
                    "instructions": [
                      {
                        "type": "TimelineAddEntries",
                        "entries": [
                          {
                            "entryId": "home-conversation-100",
                            "content": {
                              "entryType": "TimelineTimelineModule",
                              "items": [
                                {
                                  "entryId": "home-conversation-100-tweet-101",
                                  "item": {
                                    "itemContent": {
                                      "tweet_results": {
                                        "result": {
                                          "__typename": "Tweet",
                                          "rest_id": "101",
                                          "core": { "user_results": { "result": { "legacy": { "name": "Main Author", "screen_name": "mainauthor" } } } },
                                          "legacy": { "id_str": "101", "full_text": "Main viral thread post" }
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "entryId": "home-conversation-100-tweet-102",
                                  "item": {
                                    "itemContent": {
                                      "tweet_results": {
                                        "result": {
                                          "__typename": "Tweet",
                                          "rest_id": "102",
                                          "core": { "user_results": { "result": { "legacy": { "name": "Random Reply", "screen_name": "replyguy" } } } },
                                          "legacy": { "id_str": "102", "full_text": "0 reply sub-comment" }
                                        }
                                      }
                                    }
                                  }
                                }
                              ]
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val feedParsed = XGraphQlParser.parseTweetsFromGraphQl(convJson, primaryEntryOnlyForModules = true)
        assertEquals(1, feedParsed.size)
        assertEquals("101", feedParsed[0].id)

        val detailParsed = XGraphQlParser.parseTweetsFromGraphQl(convJson, primaryEntryOnlyForModules = false)
        assertEquals(2, detailParsed.size)
    }

    @Test
    fun parsesQuotedXArticleTweetWithCoverImage() {
        val articleQuoteJson = """
            {
              "data": {
                "threaded_conversation_with_injections_v2": {
                  "instructions": [
                    {
                      "type": "TimelineAddEntries",
                      "entries": [
                        {
                          "entryId": "tweet-2137189004282040549",
                          "content": {
                            "itemContent": {
                              "tweet_results": {
                                "result": {
                                  "__typename": "Tweet",
                                  "rest_id": "2137189004282040549",
                                  "core": {
                                    "user_results": {
                                      "result": {
                                        "rest_id": "1001",
                                        "core": {
                                          "name": "Abdullah",
                                          "screen_name": "abd_ullah11112"
                                        }
                                      }
                                    }
                                  },
                                  "note_tweet": {
                                    "note_tweet_results": {
                                      "result": {
                                        "text": "Deep reflection on neuroplasticity and habits."
                                      }
                                    }
                                  },
                                  "legacy": {
                                    "id_str": "2137189004282040549",
                                    "full_text": "Deep reflection https://t.co/quotedarticle",
                                    "created_at": "Mon Dec 28 10:00:00 +0000 2026",
                                    "entities": {
                                      "urls": [
                                        {
                                          "url": "https://t.co/quotedarticle",
                                          "expanded_url": "https://x.com/alexeixbt/status/2086051211271196886",
                                          "display_url": "x.com/alexeixbt/stat..."
                                        }
                                      ]
                                    }
                                  },
                                  "quoted_status_result": {
                                    "result": {
                                      "__typename": "Tweet",
                                      "rest_id": "2086051211271196886",
                                      "core": {
                                        "user_results": {
                                          "result": {
                                            "rest_id": "2002",
                                            "is_blue_verified": true,
                                            "core": {
                                              "name": "Alexei",
                                              "screen_name": "alexeixbt"
                                            }
                                          }
                                        }
                                      },
                                      "article": {
                                        "article_results": {
                                          "result": {
                                            "title": "Neuroplasticity: How Repetition Quietly Decides Who You Become",
                                            "preview_text": "Every repeated thought strengthens neural pathways.",
                                            "cover_media": {
                                              "media_info": {
                                                "original_img_url": "https://pbs.twimg.com/media/article_cover.jpg",
                                                "original_img_width": 1600,
                                                "original_img_height": 900
                                              }
                                            }
                                          }
                                        }
                                      },
                                      "legacy": {
                                        "id_str": "2086051211271196886",
                                        "full_text": "https://t.co/articleonly",
                                        "created_at": "Sat Dec 26 09:00:00 +0000 2026",
                                        "entities": {
                                          "urls": [
                                            {
                                              "url": "https://t.co/articleonly",
                                              "expanded_url": "https://x.com/i/article/2086051211271196886",
                                              "display_url": "x.com/i/article/2086…"
                                            }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val tweets = XGraphQlParser.parseTweetsFromGraphQl(articleQuoteJson)
        assertEquals(1, tweets.size)

        val t = tweets.first()
        assertEquals("2137189004282040549", t.id)
        val qt = t.quotedTweet
        assertNotNull(qt)
        assertEquals("2086051211271196886", qt!!.id)
        assertEquals("alexeixbt", qt.author.handle)
        assertTrue(qt.text.contains("Neuroplasticity"))
        assertTrue(qt.text.contains("neural pathways"))
        assertEquals(1, qt.media.size)
        assertEquals("https://pbs.twimg.com/media/article_cover.jpg?name=large", qt.media.first().mediaUrl)
    }

    @Test
    fun parsesDomFallbackTweetWithQuotedTweet() {
        val domJson = """
            [
              {
                "id": "555222",
                "name": "Reviewer",
                "handle": "@reviewer",
                "text": "Great read below!",
                "quotedTweet": {
                  "id": "999888",
                  "name": "Original Author",
                  "handle": "@orig_author",
                  "text": "Quoted thread summary",
                  "relativeTime": "2h",
                  "thumbnailUrl": "https://pbs.twimg.com/media/q_cover.jpg",
                  "url": "https://x.com/orig_author/status/999888"
                }
              }
            ]
        """.trimIndent()

        val tweets = XGraphQlParser.parseDomFallbackTweets(domJson)
        assertEquals(1, tweets.size)
        val qt = tweets.first().quotedTweet
        assertNotNull(qt)
        assertEquals("999888", qt!!.id)
        assertEquals("orig_author", qt.author.handle)
        assertEquals("Quoted thread summary", qt.text)
        assertEquals(1, qt.media.size)
        assertEquals("https://pbs.twimg.com/media/q_cover.jpg", qt.media.first().mediaUrl)
    }

    @Test
    fun keepsSelfThreadChainInHomeModuleWhileFilteringThirdPartyReplies() {
        val threadJson = """
            {
              "data": {
                "home": {
                  "home_timeline_urt": {
                    "instructions": [
                      {
                        "type": "TimelineAddEntries",
                        "entries": [
                          {
                            "entryId": "home-conversation-2137431854177530107",
                            "content": {
                              "entryType": "TimelineTimelineModule",
                              "items": [
                                {
                                  "item": {
                                    "itemContent": {
                                      "tweet_results": {
                                        "result": {
                                          "__typename": "Tweet",
                                          "rest_id": "2137431854177530107",
                                          "core": { "user_results": { "result": { "legacy": { "name": "International Cyber Digest", "screen_name": "IntCyberDigest" } } } },
                                          "legacy": {
                                            "id_str": "2137431854177530107",
                                            "conversation_id_str": "2137431854177530107",
                                            "full_text": "Part 1 of the router vulnerability report"
                                          }
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "item": {
                                    "itemContent": {
                                      "tweet_results": {
                                        "result": {
                                          "__typename": "Tweet",
                                          "rest_id": "2137431855029010824",
                                          "core": { "user_results": { "result": { "legacy": { "name": "International Cyber Digest", "screen_name": "IntCyberDigest" } } } },
                                          "legacy": {
                                            "id_str": "2137431855029010824",
                                            "conversation_id_str": "2137431854177530107",
                                            "in_reply_to_status_id_str": "2137431854177530107",
                                            "in_reply_to_screen_name": "IntCyberDigest",
                                            "full_text": "Part 2: He built working exploits for TP-Link and ASUS."
                                          }
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "item": {
                                    "itemContent": {
                                      "tweet_results": {
                                        "result": {
                                          "__typename": "Tweet",
                                          "rest_id": "2137431999999999999",
                                          "core": { "user_results": { "result": { "legacy": { "name": "Random Commenter", "screen_name": "randomuser" } } } },
                                          "legacy": {
                                            "id_str": "2137431999999999999",
                                            "conversation_id_str": "2137431854177530107",
                                            "in_reply_to_status_id_str": "2137431855029010824",
                                            "in_reply_to_screen_name": "IntCyberDigest",
                                            "full_text": "Whoa scary!"
                                          }
                                        }
                                      }
                                    }
                                  }
                                }
                              ]
                            }
                          },
                          {
                            "entryId": "cursor-bottom-123",
                            "content": {
                              "cursorType": "Bottom",
                              "value": "DAABCgABGcursorBottomToken999"
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val feedParsed = XGraphQlParser.parseTweetsFromGraphQl(threadJson, primaryEntryOnlyForModules = true)
        assertEquals(2, feedParsed.size)
        assertEquals("2137431854177530107", feedParsed[0].id)
        assertEquals("2137431855029010824", feedParsed[1].id)
        assertEquals("2137431854177530107", feedParsed[1].inReplyToTweetId)
        assertEquals("2137431854177530107", feedParsed[1].conversationId)

        val cursor = XGraphQlParser.extractBottomCursor(threadJson)
        assertEquals("DAABCgABGcursorBottomToken999", cursor)
    }

    @Test
    fun normalizesTwitterPhotoUrlsWithoutDoubleQueryParamsAndParsesCardPhotos() {
        assertEquals(
            "https://pbs.twimg.com/media/Abc123.jpg?name=large",
            XGraphQlParser.normalizeTwitterPhotoUrl("https://pbs.twimg.com/media/Abc123.jpg")
        )
        assertEquals(
            "https://pbs.twimg.com/media/Abc123.png?name=large",
            XGraphQlParser.normalizeTwitterPhotoUrl("https://pbs.twimg.com/media/Abc123.png")
        )
        assertEquals(
            "https://pbs.twimg.com/media/Abc123?format=jpg&name=large",
            XGraphQlParser.normalizeTwitterPhotoUrl("https://pbs.twimg.com/media/Abc123?format=jpg")
        )
        assertEquals(
            "https://pbs.twimg.com/media/Abc123?format=webp&name=medium",
            XGraphQlParser.normalizeTwitterPhotoUrl("https://pbs.twimg.com/media/Abc123?format=webp&name=medium")
        )

        val cardPhotoJson = """
            {
              "data": {
                "tweet_results": {
                  "result": {
                    "__typename": "Tweet",
                    "rest_id": "7770001",
                    "core": { "user_results": { "result": { "legacy": { "name": "News", "screen_name": "newsdesk" } } } },
                    "legacy": { "id_str": "7770001", "full_text": "Breaking report on Wi-Fi routers" },
                    "card": {
                      "legacy": {
                        "binding_values": [
                          {
                            "key": "summary_photo_image_large",
                            "value": {
                              "image_value": {
                                "url": "https://pbs.twimg.com/card_img/12345/card.jpg",
                                "width": 1200,
                                "height": 630
                              }
                            }
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val tweets = XGraphQlParser.parseTweetsFromGraphQl(cardPhotoJson)
        assertEquals(1, tweets.size)
        assertEquals(1, tweets.first().media.size)
        assertEquals("https://pbs.twimg.com/card_img/12345/card.jpg", tweets.first().media.first().mediaUrl)
    }

    @Test
    fun parsesFxTwitterFallbackTweetWithParentChainAndCounts() {
        val fxJson = """
            {
              "code": 200,
              "message": "OK",
              "tweet": {
                "id": "2137431855029010824",
                "text": "He built working exploits for the TP-Link Archer C20 and ASUS RT-AX53U.",
                "author": {
                  "id": "1831435289341894656",
                  "name": "International Cyber Digest",
                  "screen_name": "IntCyberDigest",
                  "avatar_url": "https://pbs.twimg.com/profile_images/1831435438562615296/imkSFey2_200x200.jpg",
                  "verification": { "verified": true }
                },
                "replies": 14,
                "retweets": 87,
                "likes": 532,
                "quotes": 9,
                "views": 18400,
                "created_at": "Mon Dec 28 06:14:00 +0000 2026",
                "lang": "en",
                "replying_to": "IntCyberDigest",
                "replying_to_status": "2137431854177530107"
              }
            }
        """.trimIndent()

        val parsed = FxTwitterFallback.parseFxTweetJson(fxJson)
        assertNotNull(parsed)
        assertEquals("2137431855029010824", parsed!!.id)
        assertEquals("IntCyberDigest", parsed.author.handle)
        assertEquals(532, parsed.likeCount)
        assertEquals(14, parsed.replyCount)
        assertEquals(87, parsed.retweetCount)
        assertEquals(9, parsed.quoteCount)
        assertEquals(18400L, parsed.viewCount)
        assertEquals("2137431854177530107", parsed.inReplyToTweetId)
        assertEquals("IntCyberDigest", parsed.replyingTo)
    }

    @Test
    fun parsesFullTweetDetailConversationThreadWithRepliesAndAncestors() {
        val tweetDetailJson = """
            {
              "data": {
                "threaded_conversation_with_injections_v2": {
                  "instructions": [
                    {
                      "type": "TimelineAddEntries",
                      "entries": [
                        {
                          "entryId": "tweet-2137431854177530107",
                          "content": {
                            "__typename": "TimelineTimelineItem",
                            "itemContent": {
                              "tweet_results": {
                                "result": {
                                  "__typename": "Tweet",
                                  "rest_id": "2137431854177530107",
                                  "core": { "user_results": { "result": { "legacy": { "name": "International Cyber Digest", "screen_name": "IntCyberDigest" } } } },
                                  "legacy": {
                                    "id_str": "2137431854177530107",
                                    "conversation_id_str": "2137431854177530107",
                                    "full_text": "Part 1: Wi-Fi router flaw",
                                    "favorite_count": 23,
                                    "reply_count": 3,
                                    "retweet_count": 3
                                  }
                                }
                              }
                            }
                          }
                        },
                        {
                          "entryId": "tweet-2137431855029010824",
                          "content": {
                            "__typename": "TimelineTimelineItem",
                            "itemContent": {
                              "tweet_results": {
                                "result": {
                                  "__typename": "Tweet",
                                  "rest_id": "2137431855029010824",
                                  "core": { "user_results": { "result": { "legacy": { "name": "International Cyber Digest", "screen_name": "IntCyberDigest" } } } },
                                  "legacy": {
                                    "id_str": "2137431855029010824",
                                    "conversation_id_str": "2137431854177530107",
                                    "in_reply_to_status_id_str": "2137431854177530107",
                                    "in_reply_to_screen_name": "IntCyberDigest",
                                    "full_text": "Part 2: Exploits for TP-Link and ASUS",
                                    "favorite_count": 12,
                                    "reply_count": 2
                                  }
                                }
                              }
                            }
                          }
                        },
                        {
                          "entryId": "conversationthread-9001",
                          "content": {
                            "__typename": "TimelineTimelineModule",
                            "items": [
                              {
                                "entryId": "conversationthread-9001-tweet-9002",
                                "item": {
                                  "itemContent": {
                                    "tweet_results": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "9002",
                                        "core": { "user_results": { "result": { "legacy": { "name": "Alice", "screen_name": "alice_sec" } } } },
                                        "legacy": {
                                          "id_str": "9002",
                                          "conversation_id_str": "2137431854177530107",
                                          "in_reply_to_status_id_str": "2137431855029010824",
                                          "in_reply_to_screen_name": "IntCyberDigest",
                                          "full_text": "Time to patch my Archer router!",
                                          "favorite_count": 7,
                                          "reply_count": 1
                                        }
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "entryId": "conversationthread-9001-tweet-9003",
                                "item": {
                                  "itemContent": {
                                    "tweet_results": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "9003",
                                        "core": { "user_results": { "result": { "legacy": { "name": "Bob", "screen_name": "bob_net" } } } },
                                        "legacy": {
                                          "id_str": "9003",
                                          "conversation_id_str": "2137431854177530107",
                                          "in_reply_to_status_id_str": "9002",
                                          "in_reply_to_screen_name": "alice_sec",
                                          "full_text": "Same here, checking firmware now.",
                                          "favorite_count": 2
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsed = XGraphQlParser.parseTweetsFromGraphQl(tweetDetailJson, primaryEntryOnlyForModules = false)
        assertEquals(4, parsed.size)
        assertEquals(listOf("2137431854177530107", "2137431855029010824", "9002", "9003"), parsed.map { it.id })
        assertEquals(23, parsed[0].likeCount)
        assertEquals(7, parsed[2].likeCount)
    }

    @Test
    fun parsesFlattened2026TweetWithoutLegacyWrapper() {
        val flattenedJson = """
            {
              "data": {
                "threaded_conversation_with_injections_v2": {
                  "instructions": [
                    {
                      "type": "TimelineAddEntries",
                      "entries": [
                        {
                          "entryId": "conversationthread-1",
                          "content": {
                            "__typename": "TimelineTimelineModule",
                            "items": [
                              {
                                "item": {
                                  "itemContent": {
                                    "tweetResult": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "5550001",
                                        "full_text": "Flattened reply without legacy block!",
                                        "in_reply_to_status_id_str": "2137431855029010824",
                                        "core": {
                                          "user_results": {
                                            "result": {
                                              "core": {
                                                "name": "Flat User",
                                                "screen_name": "flatuser"
                                              }
                                            }
                                          }
                                        },
                                        "metrics": {
                                          "like_count": 44,
                                          "reply_count": 6,
                                          "repost_count": 3,
                                          "quote_count": 1
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsed = XGraphQlParser.parseTweetsFromGraphQl(flattenedJson, primaryEntryOnlyForModules = false)
        assertEquals(1, parsed.size)
        val t = parsed.first()
        assertEquals("5550001", t.id)
        assertEquals("flatuser", t.author.handle)
        assertEquals("Flattened reply without legacy block!", t.text)
        assertEquals(44, t.likeCount)
        assertEquals(6, t.replyCount)
        assertEquals(3, t.retweetCount)
        assertEquals(1, t.quoteCount)
        assertEquals("2137431855029010824", t.inReplyToTweetId)
    }

    @Test
    fun parsesRelayCamelCaseTweetWithoutLegacyBlock() {
        val relayJson = """
            {
              "data": {
                "post": {
                  "tweetResult": {
                    "result": {
                      "__typename": "Tweet",
                      "restId": "8880002",
                      "fullText": "Relay camelCase reply from 2026 x-web!",
                      "inReplyToStatusIdStr": "2137455936000000001",
                      "conversationIdStr": "2137455936000000001",
                      "favoriteCount": 19,
                      "replyCount": 4,
                      "retweetCount": 2,
                      "quoteCount": 1,
                      "author": {
                        "restId": "9001",
                        "name": "Relay Author",
                        "screenName": "relay_dev",
                        "isBlueVerified": true
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = XGraphQlParser.parseTweetsFromGraphQl(relayJson, primaryEntryOnlyForModules = false)
        assertEquals(1, parsed.size)
        val t = parsed.first()
        assertEquals("8880002", t.id)
        assertEquals("relay_dev", t.author.handle)
        assertEquals("Relay Author", t.author.name)
        assertTrue(t.author.isVerified)
        assertEquals("Relay camelCase reply from 2026 x-web!", t.text)
        assertEquals(19, t.likeCount)
        assertEquals(4, t.replyCount)
        assertEquals(2, t.retweetCount)
        assertEquals(1, t.quoteCount)
        assertEquals("2137455936000000001", t.inReplyToTweetId)
        assertEquals("2137455936000000001", t.conversationId)
    }

    @Test
    fun filtersDiscoverMoreRelatedTweetsFromGraphQlDetail() {
        val detailWithDiscover = """
            {
              "data": {
                "threaded_conversation_with_injections_v2": {
                  "instructions": [
                    {
                      "type": "TimelineAddEntries",
                      "entries": [
                        {
                          "entryId": "tweet-2000000000000000100",
                          "content": {
                            "itemContent": {
                              "tweet_results": {
                                "result": {
                                  "__typename": "Tweet",
                                  "rest_id": "2000000000000000100",
                                  "core": { "user_results": { "result": { "core": { "name": "Alice", "screen_name": "alice" } } } },
                                  "legacy": { "id_str": "2000000000000000100", "full_text": "Main focal tweet", "conversation_id_str": "2000000000000000100" }
                                }
                              }
                            }
                          }
                        },
                        {
                          "entryId": "conversationthread-2000000000000000200",
                          "content": {
                            "items": [
                              {
                                "item": {
                                  "itemContent": {
                                    "tweet_results": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "2000000000000000200",
                                        "core": { "user_results": { "result": { "core": { "name": "Bob", "screen_name": "bob" } } } },
                                        "legacy": {
                                          "id_str": "2000000000000000200",
                                          "full_text": "Genuine reply!",
                                          "in_reply_to_status_id_str": "2000000000000000100",
                                          "conversation_id_str": "2000000000000000100"
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "entryId": "tweetdetailrelatedtweets-12345",
                          "content": {
                            "items": [
                              {
                                "item": {
                                  "itemContent": {
                                    "tweet_results": {
                                      "result": {
                                        "__typename": "Tweet",
                                        "rest_id": "2000000000000000999",
                                        "core": { "user_results": { "result": { "core": { "name": "Random", "screen_name": "random" } } } },
                                        "legacy": { "id_str": "2000000000000000999", "full_text": "Unrelated Discover More post!", "conversation_id_str": "2000000000000000999" }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsed = XGraphQlParser.parseTweetsFromGraphQl(detailWithDiscover, primaryEntryOnlyForModules = false)
        assertEquals(listOf("2000000000000000100", "2000000000000000200"), parsed.map { it.id })
    }

    @Test
    fun splitThreadDetailExcludesUnrelatedTweetsFromChainsAndReplies() {
        val alice = TweetAuthor(name = "Alice", handle = "alice")
        val bob = TweetAuthor(name = "Bob", handle = "bob")
        val rando = TweetAuthor(name = "Rando", handle = "rando")

        val ancestor1 = Tweet(
            id = "2000000000000000050",
            author = alice,
            text = "Thread part 1/3",
            createdAt = "",
            relativeTime = "3h",
            conversationId = "2000000000000000050"
        )
        val unrelatedBefore = Tweet(
            id = "2000000000000000075",
            author = rando,
            text = "Unrelated Home tweet wedged before focal",
            createdAt = "",
            relativeTime = "2h",
            conversationId = "2000000000000000075"
        )
        val focal = Tweet(
            id = "2000000000000000100",
            author = alice,
            text = "Thread part 2/3 (focal)",
            createdAt = "",
            relativeTime = "2h",
            inReplyToTweetId = "2000000000000000050",
            conversationId = "2000000000000000050"
        )
        val continuation = Tweet(
            id = "2000000000000000120",
            author = alice,
            text = "Thread part 3/3",
            createdAt = "",
            relativeTime = "2h",
            inReplyToTweetId = "2000000000000000100",
            conversationId = "2000000000000000050"
        )
        val realReply = Tweet(
            id = "2000000000000000200",
            author = bob,
            text = "Awesome thread!",
            createdAt = "",
            relativeTime = "1h",
            inReplyToTweetId = "2000000000000000100",
            conversationId = "2000000000000000050"
        )
        val domReplyNoConv = Tweet(
            id = "2000000000000000250",
            author = bob,
            text = "DOM-only reply without conversationId",
            createdAt = "",
            relativeTime = "30m"
        )
        val unrelatedDiscoverNewer = Tweet(
            id = "2000000000000000300",
            author = rando,
            text = "Discover more unrelated newer post",
            createdAt = "",
            relativeTime = "20m",
            conversationId = "2000000000000000300"
        )
        val unrelatedOlderDom = Tweet(
            id = "2000000000000000010",
            author = rando,
            text = "Older tweet from Discover More without conversationId",
            createdAt = "",
            relativeTime = "1d"
        )
        val leakedRepost = Tweet(
            id = "2000000000000000400",
            author = rando,
            text = "Leaked repost",
            createdAt = "",
            relativeTime = "10m",
            repostedBy = "Someone"
        )

        val split = PtichkaViewModel.splitThreadDetail(
            focal = focal,
            allTweets = listOf(
                ancestor1,
                unrelatedBefore,
                focal,
                continuation,
                realReply,
                domReplyNoConv,
                unrelatedDiscoverNewer,
                unrelatedOlderDom,
                leakedRepost
            )
        )

        assertEquals(listOf("2000000000000000050"), split.ancestors.map { it.id })
        assertEquals(listOf("2000000000000000120"), split.continuations.map { it.id })
        assertEquals(listOf("2000000000000000200", "2000000000000000250"), split.replies.map { it.id })
    }
}

package ch.coachdave.tchutchu.controller

import ch.coachdave.tchutchu.ai.{BotLevel, BotPlayer, Hints, SpectatedBot}
import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.game.{Game, GameMap, GameState, Player, PlayerId, Ticket, UserAction}
import ch.coachdave.tchutchu.mapgen.{GenParams, MapService}
import ch.coachdave.tchutchu.net.MapSerdes
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.scala.DefaultScalaModule
import ch.coachdave.tchutchu.model.{ClientNotification, MetaAction, TchuMessage}
import ch.coachdave.tchutchu.net.{MessageId, RemotePlayerProxyWS}
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.model.MetaAction.*
import ch.coachdave.tchutchu.net.Serdes.string

import collection.JavaConverters.*
import org.springframework.beans.factory.annotation.Autowired

import java.security.Principal
import org.springframework.messaging.handler.annotation.{Header, MessageMapping, SendTo}
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.messaging.simp.annotation.{SendToUser, SubscribeMapping}
import org.springframework.stereotype.Controller
import org.springframework.web.servlet.function.ServerRequest.Headers
import org.springframework.web.util.HtmlUtils
import com.google.common.cache.{Cache, CacheBuilder, CacheLoader}

import java.util.UUID
import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue, Executors, TimeUnit}
import org.slf4j.LoggerFactory
import scala.annotation.tailrec
import scala.collection.mutable

@Controller
class TchuTchuController(mapService: MapService) {

  private val mapJson = JsonMapper.builder().addModule(DefaultScalaModule).build()

  def getCache[K, V](neutralE: V): Cache[K, V] = CacheBuilder.newBuilder().expireAfterAccess(24, TimeUnit.HOURS).asInstanceOf[CacheBuilder[K, V]]
    .build(new CacheLoader[K, V] {
      override def load(key: K): V =
        println(s"Invalid call with key $key")
        neutralE
    })

  @Autowired
  private val messagingTemplate : SimpMessagingTemplate = null


  private val userIdToGameId: Cache[String, String] = getCache("")
  private val userIdToPlayerId: Cache[String, PlayerId] = getCache(null)
  private val gameIdToGameState: Cache[String, GameState] = getCache(null)
  private val shortNameGameToGameId: Cache[String, String] = getCache("")
  private val gameIdToMap: Cache[String, GameMap] = getCache(GameMap.swiss)

  private val queue = new ConcurrentLinkedQueue[String]()

  private val log = LoggerFactory.getLogger(classOf[TchuTchuController])
  /** One lock per game: human messages and bot moves must not interleave. */
  private val gameLocks = new ConcurrentHashMap[String, AnyRef]()
  private def withGameLock[T](gameId: String)(body: => T): T = gameLocks.computeIfAbsent(gameId, _ => new Object).synchronized(body)
  private val botScheduler = Executors.newSingleThreadScheduledExecutor { r =>
    val t = new Thread(r, "tchutchu-bot"); t.setDaemon(true); t
  }


  @MessageMapping(Array("/tchu"))
  def handleClientCommand(message: TchuMessage, principal: Principal): Unit =
    val userId: String = if message.userId.isEmpty then principal.getName else message.userId
    println(userId)
    println(message)
    message.metaAction match
      case INIT_GAME =>
        require(!(userIdToGameId.asMap() containsKey userId)) //TODO IllegalArgument controller advice?
        val playerData::shortName::mapSpec : List[String] = message.data.split(" ").toList
        val (playerName, playerPicture) = parsePlayerData(string.deserialize(playerData))
        val gameMap = mapSpec.headOption.map(spec => loadMap(spec, principal)).getOrElse(GameMap.swiss)
        sendMap(principal, gameMap)
        val gameId: String = initGame(playerName, playerPicture, principal, userId, gameMap)
        val confirmedShortName = determineShortName(shortName)
        shortNameGameToGameId.asMap().put(confirmedShortName, gameId)
        val okPrefix = if confirmedShortName == shortName then "ok" else "nok"
        messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events", ClientNotification(MessageId.GAME_ID.toString, s"$okPrefix $confirmedShortName"))

      case JOIN_SPECIFIC_GAME =>
        require(!(userIdToGameId.asMap() containsKey userId))
        val playerData::shortName::Nil : List[String] = message.data.split(" ").toList
        val (playerName, playerPicture) = parsePlayerData(string.deserialize(playerData))
        val playerId: PlayerId = PlayerId.PLAYER_2
        val gameId = shortNameGameToGameId.asMap().get(shortName)
        sendMap(principal, mapOf(gameId))
        joinGame(principal, userId, gameId, playerName, playerPicture, playerId)
        shortNameGameToGameId.asMap().remove(shortName)
        //TODO messaging tells player blabla joined the game?

      case JOIN_ANY_GAME =>
        val (playerName, playerPicture) = parsePlayerData(string.deserialize(message.data))
        if queue.isEmpty then
          sendMap(principal, GameMap.swiss)
          queue.add(initGame(playerName, playerPicture, principal, userId, GameMap.swiss))
        else
          val gameId = queue.remove()
          sendMap(principal, GameMap.swiss)
          joinGame(principal, userId, gameId, playerName, playerPicture, PlayerId.PLAYER_2)

      case PLAY_BOT =>
        require(!(userIdToGameId.asMap() containsKey userId))
        // data: "<player> <mapSpec or empty> <level>"
        val playerData :: rest = message.data.split(" ", -1).toList: @unchecked
        val (playerName, playerPicture) = parsePlayerData(string.deserialize(playerData))
        val gameMap = rest.headOption.filter(_.nonEmpty).map(spec => loadMap(spec, principal)).getOrElse(GameMap.swiss)
        val level = rest.lift(1).map(BotLevel.parse).getOrElse(BotLevel.Sharp)
        sendMap(principal, gameMap)
        val gameId = initGame(playerName, playerPicture, principal, userId, gameMap)
        val botName = BotPlayer.Names(scala.util.Random.nextInt(BotPlayer.Names.size))
        val bot = BotPlayer(new Info(botName), gameMap, () => scheduleBot(gameId), level)
        withGameLock(gameId) {
          gameIdToGameState.asMap.put(gameId, Game.joiningGame(gameIdToGameState.asMap.get(gameId), bot, PlayerId.PLAYER_2))
        }

      case WATCH_BOTS =>
        require(!(userIdToGameId.asMap() containsKey userId))
        // data: "<mapSpec or empty> <level 1> <level 2> <normal|fast>"
        val parts = message.data.split(" ", -1).toList
        val gameMap = parts.headOption.filter(_.nonEmpty).map(spec => loadMap(spec, principal)).getOrElse(GameMap.swiss)
        val level1 = parts.lift(1).map(BotLevel.parse).getOrElse(BotLevel.Sharp)
        val level2 = parts.lift(2).map(BotLevel.parse).getOrElse(BotLevel.Sharp)
        val gameId = generateGameId()
        if parts.lift(3).contains("fast") then fastGames.add(gameId)
        val name1 :: name2 :: _ = scala.util.Random.shuffle(BotPlayer.Names.toList): @unchecked
        val viewer = RemotePlayerProxyWS(messagingTemplate, principal.getName, new Info("Spectator"), MapSerdes(gameMap))
        val bot1 = SpectatedBot(new Info(s"$name1 · ${level1.toString.toLowerCase}"), gameMap, () => scheduleBot(gameId), level1, viewer)
        val bot2 = BotPlayer(new Info(s"$name2 · ${level2.toString.toLowerCase}"), gameMap, () => scheduleBot(gameId), level2)
        sendMap(principal, gameMap)
        messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events", ClientNotification(MessageId.SPECTATE.toString, ""))
        gameIdToMap.asMap.put(gameId, gameMap)
        userIdToGameId.asMap().put(userId, gameId)
        userIdToPlayerId.asMap().put(userId, PlayerId.PLAYER_1)
        messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events", ClientNotification(MessageId.USER_ID.toString, userId))
        withGameLock(gameId) {
          val waiting = Game.initGame(bot1, PlayerId.PLAYER_1, SortedBag.of(gameMap.tickets.asJava))
          gameIdToGameState.asMap.put(gameId, waiting)
          gameIdToGameState.asMap.put(gameId, Game.joiningGame(waiting, bot2, PlayerId.PLAYER_2))
        }

      case RECONNECT =>
        val gameId = userIdToGameId.asMap.get(userId)
        if gameId == null then
          messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events",
            ClientNotification(MessageId.RECONNECT.toString, userId))
        else
          val gs = gameIdToGameState.asMap.get(gameId)
          val playerId = userIdToPlayerId.asMap.get(userId)
          sendMap(principal, mapOf(gameId))
          gameIdToGameState.asMap.put(gameId, Game.updatePlayer(gs, principal.getName, playerId))

      case PLAY =>
        val gameId = userIdToGameId.asMap.get(userId)
        if gameId == null then
          messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events",
            ClientNotification(MessageId.RECONNECT.toString, userId))
        else
          val playerId = userIdToPlayerId.asMap.get(userId)
          // a spectator sits behind a computer player and cannot move for it
          val seat = Option(gameIdToGameState.asMap.get(gameId)).flatMap(_.playerMap.get(playerId))
          if !seat.exists(_.isInstanceOf[BotPlayer]) then applyPlay(gameId, playerId, message.playAction, message.data)


      case FORFEIT =>
        for
          gameId <- Option(userIdToGameId.asMap.get(userId))
          playerId <- Option(userIdToPlayerId.asMap.get(userId))
        do forfeit(gameId, playerId)

      case CHAT =>
        println("CHAT case")
        val gameId = Option(userIdToGameId.asMap.get(userId))
        gameId match
          case Some(gId) =>
            val playerName = string.serialize(gameIdToGameState.asMap.get(gId).playerMap(userIdToPlayerId.asMap.get(userId)).getInfo.getPlayerName)
            gameIdToGameState.asMap.get(gId).playerMap foreach ( _._2.sendChatMessage(s"$playerName ${message.data}"))
          case None =>
            val pseudoName = string.serialize(s"User-${userId.substring(userId.length - 3)}")
            messagingTemplate.convertAndSend("/topic/tchu-events",
              ClientNotification(MessageId.CHAT.toString,  s"$pseudoName ${message.data}"))

      case HINT =>
        for
          gameId <- Option(userIdToGameId.asMap.get(userId))
          playerId <- Option(userIdToPlayerId.asMap.get(userId))
        do
          val hint = withGameLock(gameId) {
            Option(gameIdToGameState.asMap.get(gameId)).filter(_.playerState(playerId).isDefined).map(gs => Hints.forPlayer(gs, playerId, mapOf(gameId)))
          }
          hint.foreach(h => messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events", ClientNotification(MessageId.HINT.toString, h.toJson)))

      case SAVE =>
        ???

      case LOAD =>
        ???


  /** Applies one player's move and stores the new state (the final state too, so nobody can play after the end). */
  private def applyPlay(gameId: String, playerId: PlayerId, action: UserAction, data: String): Unit = withGameLock(gameId) {
    val gs = gameIdToGameState.asMap.get(gameId)
    val newGameState = Game.updateGame(gs, playerId, action, data, MapSerdes(mapOf(gameId)))
    if newGameState.isOver then Game.endPhase(newGameState, mapOf(gameId))
    gameIdToGameState.asMap.put(gameId, newGameState)
  }

  /** A human gives up: the game ends at once and the rival wins. Ignored for spectators, unstarted and finished games. */
  private def forfeit(gameId: String, playerId: PlayerId): Unit = withGameLock(gameId) {
    Option(gameIdToGameState.asMap.get(gameId))
      .filter(gs => gs.isGameFull && !gs.isOver)
      .filterNot(_.playerMap.get(playerId).exists(_.isInstanceOf[BotPlayer]))
      .foreach(gs => gameIdToGameState.asMap.put(gameId, Game.forfeit(gs, playerId, mapOf(gameId))))
    fastGames.remove(gameId)
  }

  /** Lets the computer players of a game think for a moment, then make a move. */
  private def scheduleBot(gameId: String): Unit = if botRunPending.add(gameId) then
    val base = if fastGames.contains(gameId) then math.min(botDelayMs, 140L) else botDelayMs
    botScheduler.schedule((() => runBot(gameId)): Runnable, base + scala.util.Random.nextInt(base.toInt + 1), TimeUnit.MILLISECONDS)

  /** Thinking time of the computer player; TCHUTCHU_BOT_DELAY_MS=20 makes local end-to-end runs fast. */
  private val botDelayMs: Long = sys.env.get("TCHUTCHU_BOT_DELAY_MS").flatMap(_.toLongOption).filter(_ >= 0).getOrElse(700L)
  /** Games with a computer move already on the scheduler: every state update wakes every bot of the game, and
   *  without this two bots watching each other doubled the scheduled moves each turn and raced through the game. */
  private val botRunPending = ConcurrentHashMap.newKeySet[String]()
  /** Games watched at "fast" speed. */
  private val fastGames = ConcurrentHashMap.newKeySet[String]()

  /** One move per run: the first computer player that has something to do moves; the new state wakes whoever is next. */
  private def runBot(gameId: String): Unit =
    botRunPending.remove(gameId)
    try
      val bots = Option(gameIdToGameState.asMap.get(gameId)).toList.flatMap(_.playerMap.collect { case (pId, b: BotPlayer) => (pId, b) })
      bots.foreach(_._2.woken())
      withGameLock(gameId) {
        val gs = gameIdToGameState.asMap.get(gameId)
        bots.iterator.flatMap { case (botId, bot) => bot.nextAction(gs).map(move => (botId, bot, move)) }.take(1).foreach { case (botId, bot, (action, data)) =>
          try applyPlay(gameId, botId, action, data)
          catch case e: Exception =>
            log.warn("Bot move {} {} rejected in game {}: {}", action, data, gameId, e.getMessage)
            bot.fallbackAction(gameIdToGameState.asMap.get(gameId)).foreach((a, d) => applyPlay(gameId, botId, a, d))
        }
        if gameIdToGameState.asMap.get(gameId).isOver then fastGames.remove(gameId)
      }
    catch case e: Exception => log.error("Bot failed in game {}", gameId, e)

  private def joinGame(principal: Principal, userId: String, gameId: String, playerName: String, playerPicture: String, playerId: PlayerId): Unit = {
    val completedInitialGameState: GameState = Game.joiningGame(gameIdToGameState.asMap.get(gameId),
      RemotePlayerProxyWS(messagingTemplate, principal.getName, new Info(playerName, playerPicture), MapSerdes(mapOf(gameId))), playerId)
    gameIdToGameState.asMap.put(gameId, completedInitialGameState)
    userIdToGameId.asMap().put(userId, gameId)
    userIdToPlayerId.asMap().put(userId, playerId)
    messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events",
      ClientNotification(MessageId.USER_ID.toString, userId))
  }

  private def initGame(playerName: String, playerPicture: String, principal: Principal, userId: String, gameMap: GameMap) = {
    val tickets: SortedBag[Ticket] = SortedBag.of(gameMap.tickets.asJava)
    val playerId: PlayerId = PlayerId.PLAYER_1
    val initialGs: GameState = Game.initGame(RemotePlayerProxyWS(messagingTemplate, username = principal.getName,
      info = new Info(playerName, playerPicture), serdes = MapSerdes(gameMap)), playerId, tickets)
    val gameId = generateGameId()
    gameIdToMap.asMap.put(gameId, gameMap)
    gameIdToGameState.asMap.put(gameId, initialGs)
    userIdToGameId.asMap().put(userId, gameId)
    userIdToPlayerId.asMap().put(userId, playerId)
    messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events",
      ClientNotification(MessageId.USER_ID.toString, userId))
    gameId
  }

  private def mapOf(gameId: String): GameMap = Option(gameId).flatMap(id => Option(gameIdToMap.asMap.get(id))).getOrElse(GameMap.swiss)

  /** Map spec from the client: base64 of "cities|seed|region". Falls back to the Swiss board if it cannot be generated. */
  private def loadMap(spec: String, principal: Principal): GameMap =
    try
      val cities :: seed :: regionParts = string.deserialize(spec).split("\\|", -1).toList: @unchecked
      GameMap.from(mapService.generate(GenParams(regionParts.mkString("|"), cities.toInt, seed.toLong)))
    catch
      case e: Exception =>
        messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events",
          ClientNotification(MessageId.RECEIVE_INFO.toString, string.serialize(s"Could not load that map (${e.getMessage}); playing on Switzerland instead.")))
        GameMap.swiss

  /** Tells the client which board to draw: an empty payload for Switzerland, otherwise the generated map as JSON. */
  private def sendMap(principal: Principal, gameMap: GameMap): Unit =
    val payload = gameMap.generated.map(m => mapJson.writeValueAsString(m)).getOrElse("")
    messagingTemplate.convertAndSendToUser(principal.getName, "/queue/tchu-events", ClientNotification(MessageId.MAP.toString, payload))

  /** Parse player data in format "name" or "name|pictureUrl" */
  private def parsePlayerData(data: String): (String, String) = {
    val parts = data.split("\\|", 2)
    if (parts.length == 2) (parts(0), parts(1)) else (parts(0), "")
  }

  @tailrec
  private def determineShortName(shortName: String): String =
    if shortNameGameToGameId.asMap() containsKey shortName then
      determineShortName(shortName + generateGameId().substring(0, 1))
    else
      shortName

  def generateGameId(): String = UUID.randomUUID().toString

}

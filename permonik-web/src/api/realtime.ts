import {
  Client,
  ReconnectionTimeMode,
  TickerStrategy,
  type IMessage,
  type StompSubscription,
} from '@stomp/stompjs'

type Listener = { connect: () => void; disconnect: () => void }
const listeners = new Set<Listener>()

const client = new Client({
  webSocketFactory: () => {
    const url = new URL('/api/ws', window.location.origin)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    return new WebSocket(url, ['v12.stomp'])
  },
  connectionTimeout: 5000,
  reconnectDelay: 2000,
  reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
  maxReconnectDelay: 30000,
  heartbeatStrategy: TickerStrategy.Worker,
  beforeConnect: async () => {
    client.connectHeaders = {}
    try {
      const response = await fetch('/api/auth/csrf', {
        signal: AbortSignal.timeout(5000),
      })
      if (response.ok) {
        const { headerName, token } = await response.json()
        client.connectHeaders = { [headerName]: token }
      }
    } catch {
      // The server rejects CONNECT without a token; the client retries after reconnecting.
    }
  },
  onConnect: () => listeners.forEach(({ connect }) => connect()),
  onWebSocketClose: () => listeners.forEach(({ disconnect }) => disconnect()),
  onStompError: () => client.forceDisconnect(),
})

export const subscribeRealtime = (
  destination: string,
  onMessage: (message: IMessage) => void,
  onReady: (subscriptionId: string) => void,
  onClose: () => void
) => {
  let subscription: StompSubscription | undefined
  const listener: Listener = {
    connect: () => {
      subscription = client.subscribe(destination, onMessage)
      onReady(subscription.id)
    },
    disconnect: () => {
      subscription = undefined
      onClose()
    },
  }
  listeners.add(listener)
  if (client.connected) listener.connect()
  else client.activate()

  return () => {
    listeners.delete(listener)
    if (client.connected) subscription?.unsubscribe()
    if (!listeners.size) void client.deactivate()
  }
}

export const publishRealtime = (destination: string, value: unknown) => {
  if (client.connected) {
    client.publish({ destination, body: JSON.stringify(value) })
  }
}

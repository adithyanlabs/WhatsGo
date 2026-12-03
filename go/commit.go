package engine

import (
	"encoding/binary"
	"sync"
	"time"

	"github.com/polymorfa/hypermeow/types/events"
)

// commitEventKind marks, in the event stream, the end of one message's events. Its payload is the
// token the app hands back through ConfirmStored. It is outside the generated EventKind numbers.
const commitEventKind = 1000

// commitTimeout is how long a message waits to be stored before it is left unconfirmed.
const commitTimeout = 60 * time.Second

type commits struct {
	mu      sync.Mutex
	last    int64
	waiting map[int64]chan bool
}

func (w *commits) open() (int64, chan bool) {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.waiting == nil {
		w.waiting = make(map[int64]chan bool)
	}
	w.last++
	done := make(chan bool, 1)
	w.waiting[w.last] = done
	return w.last, done
}

// finish answers a token once; later or unknown tokens are ignored.
func (w *commits) finish(token int64, stored bool) {
	w.mu.Lock()
	defer w.mu.Unlock()
	if done, ok := w.waiting[token]; ok {
		delete(w.waiting, token)
		done <- stored
	}
}

// ConfirmStored says whether everything sent before the token's marker is now on disk.
func (c *Client) ConfirmStored(token int64, stored bool) {
	c.commits.finish(token, stored)
}

// carriesContent says whether losing the event would lose something a chat shows.
func carriesContent(evt interface{}) bool {
	switch e := evt.(type) {
	case *events.Message:
		return true
	case *events.UndecryptableMessage:
		return e.IsUnavailable && e.UnavailableType == events.UnavailableTypeViewOnce
	}
	return false
}

// handleEventStatus returns false to keep the library from confirming a message to WhatsApp, so it
// is delivered again. For messages it returns only once the app has stored them.
func (c *Client) handleEventStatus(evt interface{}) bool {
	if c.closed.Load() {
		return false
	}
	if !carriesContent(evt) {
		c.handleEvent(evt)
		return true
	}
	token, done := c.commits.open()
	defer c.commits.finish(token, false)
	queued := c.emit(func() {
		sent := false
		defer func() {
			if !sent {
				c.commits.finish(token, false)
			}
		}()
		c.processEvent(evt)
		c.sink.OnEvent(commitEventKind, binary.BigEndian.AppendUint64(nil, uint64(token)))
		sent = true
	})
	if !queued {
		return false
	}
	timeout := time.NewTimer(c.commitTimeout)
	defer timeout.Stop()
	select {
	case stored := <-done:
		return stored
	case <-timeout.C:
		c.log.Warnf("a message was not stored in time; leaving it unconfirmed")
		return false
	case <-c.ctx.Done():
		return false
	}
}

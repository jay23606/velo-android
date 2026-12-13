package rexssh

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"strings"

	"golang.org/x/crypto/ssh"
)

// ErrNoConnection means the handshake that authorized the install is no longer connected.
var ErrNoConnection = errors.New("rexssh: the authorized login is not connected")

// InstallKey uses only the client that asked the password question. Never create a target,
// wait for a login, or retry on another connection, even for the same locator.
func (p *Pool) InstallKey(ctx context.Context, locator string, loginID int64, publicLine string) error {
	t, err := ParseTarget(locator)
	if err != nil {
		return err
	}
	if loginID <= 0 {
		return ErrNoConnection
	}
	key := t.String()
	find := func(tg *target) *sshConn {
		tg.mu.Lock()
		defer tg.mu.Unlock()
		if tg.conn != nil && tg.conn.loginID == loginID && tg.conn.alive() {
			return tg.conn
		}
		for other := range tg.others {
			if other.loginID == loginID && other.alive() {
				return other
			}
		}
		return nil
	}
	p.mu.Lock()
	var c *sshConn
	if tg := p.targets[key]; tg != nil {
		c = find(tg)
	}
	if c == nil {
		for tg := range p.left {
			if tg.key == key {
				if c = find(tg); c != nil {
					break
				}
			}
		}
	}
	p.mu.Unlock()
	if c == nil {
		return ErrNoConnection
	}
	line := strings.TrimSpace(publicLine)
	if strings.ContainsAny(line, "\r\n") {
		return errors.New("rexssh: the public key is more than one line")
	}
	_, _, options, _, err := ssh.ParseAuthorizedKey([]byte(line))
	if err != nil {
		return fmt.Errorf("rexssh: not a public key line: %w", err)
	}
	if len(options) > 0 { // command=, from= and the like would restrict or run things on the host
		return errors.New("rexssh: the public key line has options")
	}
	return installKey(ctx, c.client, line)
}

// installKeyCommand appends the line it reads on stdin to ~/.ssh/authorized_keys, on a line
// of its own, unless the file has the key already: its type and base64, side by side on a
// line, whatever comment or options that line has (the key_refused fix pasted by hand, a
// comment edited on the host). A line whose first word starts with "#" is a comment, which
// sshd ignores (a key revoked by hand), so it does not count. It creates ~/.ssh (700) and
// the file (600) when missing.
// The key travels on stdin: nothing from the phone is in the command line. Globbing is
// off, so the file's lines split into words and nothing else.
const installKeyCommand = `sh -c 'umask 077 && mkdir -p ~/.ssh && chmod 700 ~/.ssh && : >> ~/.ssh/authorized_keys && ` +
	`IFS= read -r line && set -f && set -- $line && type=$1 && key=$2 && have= && { ` +
	`while IFS= read -r l || [ -n "$l" ]; do set -- $l; case "$1" in "#"*) continue;; esac; while [ $# -ge 2 ]; do ` +
	`if [ "$1" = "$type" ] && [ "$2" = "$key" ]; then have=1; fi; shift; done; done < ~/.ssh/authorized_keys; ` +
	`[ -n "$have" ] || { if [ -n "$(tail -c 1 ~/.ssh/authorized_keys)" ]; then echo >> ~/.ssh/authorized_keys; fi; ` +
	`printf "%s\n" "$line" >> ~/.ssh/authorized_keys; }; }'`

func installKey(ctx context.Context, client *ssh.Client, line string) error {
	s, err := newSession(ctx, client)
	if err != nil {
		return err
	}
	defer s.Close()
	s.Stdin = strings.NewReader(line + "\n")
	var stderr bytes.Buffer
	s.Stderr = &limitWriter{w: &stderr, n: 4096}
	stop := context.AfterFunc(ctx, func() { s.Close() })
	defer stop()
	if err := s.Run(installKeyCommand); err != nil {
		return fmt.Errorf("rexssh: adding the key to ~/.ssh/authorized_keys: %v %s", err, strings.TrimSpace(stderr.String()))
	}
	return nil
}

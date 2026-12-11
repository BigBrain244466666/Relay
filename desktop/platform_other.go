//go:build !windows

package main

import (
	"fmt"
	"os/exec"
)

func hide(c *exec.Cmd) *exec.Cmd { return c }
func alert(s string)             { fmt.Println(s) }

func terminateTree(c *exec.Cmd) {
	if c.Process != nil {
		_ = c.Process.Kill()
	}
}

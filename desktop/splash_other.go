//go:build !windows

package main

import "fmt"

func openSplash()                  {}
func closeSplash()                 {}
func startupStage(n int, s string) { fmt.Println("Startup:", s) }

func finishSplash(marker string) {}

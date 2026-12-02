#!/usr/bin/env node
// Prints a fresh random token to paste into local-bridge/.env
"use strict";

const crypto = require("crypto");

console.log(crypto.randomBytes(24).toString("hex"));

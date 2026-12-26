#!/usr/bin/env bash

exec "${JAVA:-java}" -cp classes dev.kwer.movienight.MovieNight "$@"

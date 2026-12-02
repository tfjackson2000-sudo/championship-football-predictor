#!/usr/bin/env bash
DIR="$(cd "$(dirname "$0")" && pwd)"
echo "Starting EFL Championship Intelligent Predictor PC Server..."
java -jar "$DIR/ChampionshipPredictor-PC-1.0.0-all.jar"

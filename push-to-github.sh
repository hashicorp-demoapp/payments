#!/bin/bash

# GitHub Push Helper Script
# Usage: ./push-to-github.sh <PERSONAL_ACCESS_TOKEN>

set -e

TOKEN=$1

if [ -z "$TOKEN" ]; then
    echo "Usage: ./push-to-github.sh <PERSONAL_ACCESS_TOKEN>"
    echo ""
    echo "To create a token:"
    echo "1. Go to https://github.com/settings/tokens"
    echo "2. Click 'Generate new token (classic)'"
    echo "3. Select 'repo' scope"
    echo "4. Generate and copy the token"
    echo ""
    echo "Then run: ./push-to-github.sh ghp_xxxxxxxxxxxx"
    exit 1
fi

echo "Setting up Git remote with token..."
git remote set-url origin "https://${TOKEN}@github.com/yaogyao/payments-demo.git"

echo "Pushing branch 'feature/idempotency' to GitHub..."
git push -u origin feature/idempotency

echo ""
echo "✅ Push successful!"
echo ""
echo "Create your PR at:"
echo "https://github.com/yaogyao/payments-demo/compare/main...feature/idempotency"
echo ""
echo "Or use GitHub CLI:"
echo "gh pr create --title \"feat: add idempotency support to payment endpoint\" --fill"

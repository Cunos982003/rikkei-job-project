const fs = require('fs');
const content = fs.readFileSync('src/pages/candidate/CandidateCVPage.tsx', 'utf8');

const start = content.indexOf('export function CandidateCVPage() {');
if (start === -1) {
    console.log('Function not found');
} else {
    let braceCount = 0;
    let inString = false;
    let stringChar = null;
    let escapeNext = false;
    let bracePositions = [];

    for (let i = 0; i < content.length - start; i++) {
        const char = content[start + i];

        if (escapeNext) {
            escapeNext = false;
            continue;
        }

        if (char === '\\') {
            escapeNext = true;
            continue;
        }

        if (!inString && (char === '"' || char === "'" || char === '`')) {
            inString = true;
            stringChar = char;
        } else if (inString && char === stringChar) {
            inString = false;
            stringChar = null;
        } else if (!inString) {
            if (char === '{') {
                braceCount++;
                bracePositions.push({ pos: start + i, count: braceCount, type: 'open' });
            } else if (char === '}') {
                braceCount--;
                bracePositions.push({ pos: start + i, count: braceCount, type: 'close' });
                if (braceCount === 0) {
                    console.log('Brace count reached 0 at offset', i, 'from function start');
                    console.log('Absolute position:', start + i);
                    const ctxStart = Math.max(0, start + i - 50);
                    const ctxEnd = Math.min(content.length, start + i + 50);
                    console.log('Context: ...' + content.substring(ctxStart, ctxEnd) + '...');
                    break;
                }
            }
        }
    }
    console.log('Final brace count:', braceCount);
    console.log('Total braces:', bracePositions.length);

    // Show last few brace positions
    console.log('\nLast 20 brace positions:');
    for (let i = Math.max(0, bracePositions.length - 20); i < bracePositions.length; i++) {
        const bp = bracePositions[i];
        const line = content.substring(0, bp.pos).split('\n').length;
        const lineStart = content.lastIndexOf('\n', bp.pos) + 1;
        const lineEnd = content.indexOf('\n', bp.pos);
        const lineText = content.substring(lineStart, lineEnd === -1 ? bp.pos + 20 : lineEnd).trim();
        console.log(`  Line ${line}: ${bp.type} (count=${bp.count}) - ${lineText}`);
    }
}
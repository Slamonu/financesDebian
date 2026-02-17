const Utils = {

    formatDate(dateString, inputFormat, outputFormat){
        const tokenPatterns = {
            yyyy: '(\\d{4})',
            MM: '(\\d{2})',
            dd: '(\\d{2})',
            HH: '(\\d{2})',
            mm: '(\\d{2})',
            ss: '(\\d{2})'

        };
        // Build regex from inputFormat
        let regexPattern = inputFormat;
        Object.keys(tokenPatterns).forEach(token => {
            regexPattern = regexPattern.replace(token, tokenPatterns[token]);
        });
        const regex = new RegExp('^' + regexPattern + '$');
        const match = dateString.match(regex);

        if (!match) return null;

        // Extract values
        const map = {};
        let index = 1;

        Object.keys(tokenPatterns).forEach(token => {
            if (inputFormat.includes(token)) {
                map[token] = parseInt(match[index++], 10);
            }
        });

        const year = map.yyyy || 0;
        const month = (map.MM || 1) - 1; // JS months are 0-based
        const day = map.dd || 1;
        const hour = map.HH || 0;
        const minute = map.mm || 0;
        const second = map.ss || 0;

        const date = new Date(year, month, day, hour, minute, second);

        // Validate constructed date
        if (isNaN(date.getTime())) return null;

        // Rebuild output
        let result = outputFormat;

        const pad = (num) => String(num).padStart(2, '0');

        result = result.replace('yyyy', date.getFullYear());
        result = result.replace('MM', pad(date.getMonth() + 1));
        result = result.replace('dd', pad(date.getDate()));
        result = result.replace('HH', pad(date.getHours()));
        result = result.replace('mm', pad(date.getMinutes()));
        result = result.replace('ss', pad(date.getSeconds()));

        return result;
    },

    showAlert(message) {
        alert(message);
    },

    isEmpty(value) {
        return !value || value.trim() === "";
    }
}
import hashlib
import unittest
from unittest import mock

import publish_tablet_update as publish


class PublishTests(unittest.TestCase):
    def test_origin_requires_exact_tailnet_https_origin(self):
        self.assertEqual(publish.validate_origin('https://clock.example.ts.net:8445'), 'clock.example.ts.net')
        for value in ('http://clock.example.ts.net:8445', 'https://clock.example.ts.net',
                      'https://clock.example.ts.net:8445/', 'https://user@clock.example.ts.net:8445',
                      'https://clock.example.ts.net.evil:8445', 'https://clock.example.ts.net:8445?q=x'):
            with self.subTest(value=value), self.assertRaises(ValueError):
                publish.validate_origin(value)

    def test_publish_checks_release_and_uploads_verified_bytes(self):
        data = b'example apk'
        with mock.patch.object(publish, 'latest_tag', return_value='tablet-17'), \
             mock.patch.object(publish, 'download_apk', return_value=data) as download, \
             mock.patch.object(publish, 'verify_apk', return_value=17) as verify, \
             mock.patch.object(publish, 'upload') as upload:
            publish.publish('https://clock.example.ts.net:8445')
        download.assert_called_once_with('tablet-17')
        verify.assert_called_once_with(data, 16)
        upload.assert_called_once_with('https://clock.example.ts.net:8445', data, 17, hashlib.sha256(data).hexdigest())

    def test_invalid_release_or_verification_never_uploads(self):
        for tag, verified in [('latest', 1), ('tablet-0', 0), ('tablet-4', 5)]:
            with self.subTest(tag=tag), mock.patch.object(publish, 'latest_tag', return_value=tag), \
                 mock.patch.object(publish, 'download_apk', return_value=b'apk'), \
                 mock.patch.object(publish, 'verify_apk', return_value=verified), \
                 mock.patch.object(publish, 'upload') as upload, self.assertRaises(ValueError):
                publish.publish('https://clock.example.ts.net:8445')
            upload.assert_not_called()

    def test_http_upload_has_required_headers_and_rejects_redirect(self):
        connection = mock.Mock()
        connection.getresponse.return_value.status = 302
        with mock.patch.object(publish.http.client, 'HTTPSConnection', return_value=connection):
            with self.assertRaises(ValueError):
                publish.upload('https://clock.example.ts.net:8445', b'apk', 4, 'a' * 64)
        connection.request.assert_called_once_with('POST', '/tablet-update', body=b'apk', headers={
            'Origin': 'https://clock.example.ts.net:8445',
            'Content-Type': 'application/vnd.android.package-archive', 'Content-Length': '3',
            'X-Clock-Version': '4', 'X-Clock-SHA256': 'a' * 64})
        connection.close.assert_called_once()

    def test_size_limit_and_empty_are_rejected(self):
        for data in (b'', b'x' * (publish.MAX_APK_BYTES + 1)):
            with self.subTest(size=len(data)), self.assertRaises(ValueError):
                publish.check_apk_size(data)


if __name__ == '__main__':
    unittest.main()
